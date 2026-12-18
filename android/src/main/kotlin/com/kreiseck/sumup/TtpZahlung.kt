package com.kreiseck.sumup

import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Zahlungen über Tap to Pay. Läuft prozessweit und wird nie vom Aufrufer abgebrochen: das Geld
 * kann fließen, auch wenn die Engine weg ist. Geantwortet wird genau einmal, beim ersten
 * Endereignis; danach wird der Flow still zu Ende gesammelt.
 *
 * Kommt nach [wache] kein Endereignis, antwortet die Wache „zeitAbgelaufen“ (unklar), damit die
 * Kasse nicht für immer gesperrt bleibt. Ein späteres Endereignis geht dann an `nachtrag`.
 */
internal object TtpZahlung {
  /** Kartenwartezeit des SDK (240 s) plus Zeit für PIN und Bank. */
  const val WACHE = 420_000L

  @Volatile
  internal var wache = WACHE

  private val bereich = CoroutineScope(SupervisorJob() + Dispatchers.IO)

  // Laufende SDK-Zahlungen; der Prozesshalt gilt, solange eine läuft ([ProzessHalt]).
  private val haltSperre = Any()
  private var laufend = 0

  /**
   * [vorher] läuft im selben Bereich vor der Zahlung; liefert es ein Ergebnis, zahlt das SDK nicht
   * und dieses Ergebnis ist die Antwort. Wirft es, lief die Zahlung nie: `startFehler`.
   */
  fun starten(
    tor: TapToPayTor,
    auftrag: ZahlAuftrag,
    key: String,
    halt: ProzessHalt = KeinHalt,
    vorher: suspend () -> ZahlungRoh? = { null },
    nachtrag: (ZahlungRoh) -> Unit = {},
    antwort: (ZahlungRoh) -> Unit,
  ) {
    bereich.launch {
      val frueh = try {
        vorher()
      } catch (fehler: Throwable) {
        antwort(ttpRoh("startFehler", null, false, code = (fehler as? TtpFehler)?.code))
        if (fehler is CancellationException) throw fehler
        return@launch
      }
      if (frueh != null) {
        antwort(frueh)
        return@launch
      }
      zahlen(tor, auftrag, key, halt, nachtrag, antwort)
    }
  }

  private suspend fun zahlen(
    tor: TapToPayTor,
    auftrag: ZahlAuftrag,
    key: String,
    halt: ProzessHalt,
    nachtrag: (ZahlungRoh) -> Unit,
    antwort: (ZahlungRoh) -> Unit,
  ) {
    val karte = AtomicBoolean(false)
    val beantwortet = AtomicBoolean(false)
    val endeGesehen = AtomicBoolean(false)
    fun melde(roh: ZahlungRoh) {
      if (beantwortet.compareAndSet(false, true)) antwort(roh)
    }
    // Das erste Endereignis: Antwort, oder Nachtrag, wenn die Wache schon geantwortet hat.
    fun ende(roh: ZahlungRoh) {
      if (!endeGesehen.compareAndSet(false, true)) return
      if (beantwortet.compareAndSet(false, true)) antwort(roh) else nachtrag(roh)
    }
    synchronized(haltSperre) { if (laufend++ == 0) halt.an() }
    val waechter = bereich.launch {
      delay(wache)
      melde(ttpRoh("zeitAbgelaufen", null, karte.get()))
    }
    try {
      tor.zahlen(auftrag.betragCent, auftrag.fremdKennung, key).collect { e ->
        when (e) {
          TtpEreignis.KarteGesehen -> karte.set(true)
          is TtpEreignis.Fertig -> ende(ttpRoh("fertig", e.aus, karte.get(), erfolg = true))
          is TtpEreignis.Geschlossen -> ende(ttpRoh("geschlossen", e.aus, karte.get(), erfolg = true))
          is TtpEreignis.Gescheitert -> ende(ttpRoh("gescheitert", e.aus, karte.get(), code = e.code))
          is TtpEreignis.Abgebrochen -> ende(ttpRoh("abgebrochen", e.aus, karte.get()))
          is TtpEreignis.Unbekannt -> ende(ttpRoh("unbekannt", e.aus, karte.get()))
        }
      }
      melde(ttpRoh("ohneEreignis", null, karte.get()))
    } catch (fehler: CancellationException) {
      melde(ttpRoh("ausnahme", null, karte.get()))
      throw fehler
    } catch (fehler: Throwable) {
      melde(ttpRoh("ausnahme", null, karte.get(), code = (fehler as? TtpFehler)?.code))
    } finally {
      waechter.cancel()
      synchronized(haltSperre) { if (--laufend == 0) halt.aus() }
    }
  }

  internal fun zuruecksetzen() {
    wache = WACHE
    synchronized(haltSperre) { laufend = 0 }
  }
}

/** Rohwerte einer Tap-to-Pay-Zahlung; Betrag und Kennung kennt nur der Auftrag. Nur Text. */
internal fun ttpRoh(
  ereignis: String,
  aus: TtpAusgabe?,
  karte: Boolean,
  erfolg: Boolean? = null,
  code: Int? = null,
): ZahlungRoh {
  val transaktion = LinkedHashMap<String?, Any?>()
  aus?.txCode?.let { transaktion["transactionCode"] = it }
  aus?.kartentyp?.let { transaktion["cardType"] = it }
  aus?.endziffern?.let { transaktion["cardLastDigits"] = it }
  return ZahlungRoh(
    erfolg = erfolg,
    transaktionsCode = aus?.txCode,
    haendler = aus?.haendler,
    ohneErgebnis = false,
    keinFenster = false,
    laeuftSchon = false,
    transaktion = transaktion,
    ttpEreignis = ereignis,
    ttpKarteGesehen = karte,
    ttpFehlerCode = code?.toLong(),
  )
}
