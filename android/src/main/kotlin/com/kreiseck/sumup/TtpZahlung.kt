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
 *
 * Ist das SDK unbrauchbar ([UNBRAUCHBAR]), startet [TtpStart] es vor der nächsten Zahlung neu; erst dann, damit der
 * Hinweis des SDK stehen bleibt, bis der Händler ihn schließt. Sonst scheiterte jede weitere Zahlung, auch nach einem
 * App-Neustart (Gerätetest 18.12.2026).
 *
 * Nach der Sicherheitsprüfung (301 bis 305, z. B. Entwickleroptionen an) wird bewusst nicht neu gestartet: Das SDK merkt
 * sich das Prüfergebnis, bis die App neu startet, und Beenden macht es in diesem Zustand erst unbrauchbar.
 */
internal object TtpZahlung {
  /** Kartenwartezeit des SDK (240 s) plus Zeit für PIN und Bank. */
  const val WACHE = 420_000L

  /**
   * Das SDK zahlt erst nach Beenden und neuem Start wieder: 606 Schlüsselbindung, 108 nicht gestartet. Die
   * Schlüsselbindung kommt aus dem SDK-Prozess nur als 0 (unbekannt) an; vor der Karte schadet ein Neustart nicht.
   */
  val UNBRAUCHBAR = setOf(0, 108, 606)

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
    val unbrauchbar = AtomicBoolean(false)
    fun pruefe(code: Int?) {
      if (code in UNBRAUCHBAR && !karte.get()) unbrauchbar.set(true)
    }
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
          is TtpEreignis.Gescheitert -> {
            pruefe(e.code)
            ende(ttpRoh("gescheitert", e.aus, karte.get(), code = e.code))
          }
          is TtpEreignis.Abgebrochen -> ende(ttpRoh("abgebrochen", e.aus, karte.get()))
          is TtpEreignis.Unbekannt -> ende(ttpRoh("unbekannt", e.aus, karte.get()))
        }
      }
      melde(ttpRoh("ohneEreignis", null, karte.get()))
    } catch (fehler: CancellationException) {
      melde(ttpRoh("ausnahme", null, karte.get()))
      throw fehler
    } catch (fehler: Throwable) {
      val code = (fehler as? TtpFehler)?.code
      pruefe(code)
      melde(ttpRoh("ausnahme", null, karte.get(), code = code))
    } finally {
      waechter.cancel()
      if (unbrauchbar.get()) TtpStart.neustartVormerken()
      synchronized(haltSperre) { if (--laufend == 0) halt.aus() }
    }
  }

  /** Ob gerade keine Zahlung über das SDK läuft. */
  internal fun keineLaeuft(): Boolean = synchronized(haltSperre) { laufend == 0 }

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
