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
 * Kasse nicht für immer gesperrt bleibt. Ein späteres Endereignis geht dann an `nachtrag`, ebenso ein Erfolg nach
 * einem anderen Ende. Nach weiteren [nachfrist] zählt die Zahlung nicht mehr als laufend: endet ihr Flow nie (etwa
 * weil der SDK-Prozess weg ist), blieben sonst Prozesshalt und Neustart für immer gesperrt. Ihr Ergebnis wird
 * weiter angenommen.
 *
 * Ist das SDK unbrauchbar ([UNBRAUCHBAR]) oder für einen anderen Händler angemeldet ([FALSCHER_HAENDLER]), startet
 * [TtpStart] es vor der nächsten Zahlung neu; erst dann, damit der Hinweis des SDK stehen bleibt, bis der Händler ihn
 * schließt. Sonst scheiterte jede weitere Zahlung, auch nach einem App-Neustart (Gerätetest 18.12.2026).
 *
 * Nach der Sicherheitsprüfung (301 bis 305, z. B. Entwickleroptionen an) wird bewusst nicht neu gestartet: Das SDK merkt
 * sich das Prüfergebnis, bis die App neu startet, und Beenden macht es in diesem Zustand erst unbrauchbar.
 */
internal object TtpZahlung {
  /** Kartenwartezeit des SDK (240 s) plus Zeit für PIN und Bank. */
  const val WACHE = 420_000L

  /** So lange nach der Wache zählt eine Zahlung ohne Ende noch als laufend. */
  const val NACHFRIST = 420_000L

  /**
   * Das SDK zahlt erst nach Beenden und neuem Start wieder: 606 Schlüsselbindung, 108 nicht gestartet. Die
   * Schlüsselbindung kommt aus dem SDK-Prozess nur als 0 (unbekannt) an; vor der Karte schadet ein Neustart nicht.
   */
  val UNBRAUCHBAR = setOf(0, 108, 606)

  /**
   * Das SDK ist noch für einen anderen Händler angemeldet als der Token (401 von SumUp). Das bleibt über einen
   * App-Neustart hinweg so und endet erst mit Beenden und neuem Start.
   */
  const val FALSCHER_HAENDLER = 202

  @Volatile
  internal var wache = WACHE

  @Volatile
  internal var nachfrist = NACHFRIST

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
    val neuStarten = AtomicBoolean(false)
    val gezaehlt = AtomicBoolean(true)
    var erstesEnde: TtpEreignis? = null
    var erfolgGemeldet = false
    fun pruefe(code: Int?) {
      if ((code in UNBRAUCHBAR || code == FALSCHER_HAENDLER) && !karte.get()) neuStarten.set(true)
    }
    fun melde(roh: ZahlungRoh) {
      if (beantwortet.compareAndSet(false, true)) antwort(roh)
    }
    // Das erste Endereignis: Antwort, oder Nachtrag, wenn die Wache schon geantwortet hat. Danach zählt nur noch ein
    // Erfolg. Nach Ablehnung oder Abbruch widerspricht sich das SDK: nie „bezahlt“, aber auch nicht verschweigen.
    fun ende(e: TtpEreignis, ereignis: String, erfolg: Boolean? = null, code: Int? = null) {
      val roh = ttpRoh(ereignis, e.ausgabe(), karte.get(), erfolg, code)
      val erstes = erstesEnde
      if (erstes == null) {
        erstesEnde = e
        erfolgGemeldet = erfolg == true
        if (beantwortet.compareAndSet(false, true)) antwort(roh) else nachtrag(roh)
      } else if (erfolg == true && !erfolgGemeldet) {
        erfolgGemeldet = true
        nachtrag(if (erstes is TtpEreignis.Unbekannt) roh else roh.copy(erfolg = null))
      }
    }
    fun nichtMehrLaufend() {
      if (gezaehlt.compareAndSet(true, false)) synchronized(haltSperre) { if (--laufend == 0) halt.aus() }
    }
    // Ein Fenster einer laufenden Zahlung bleibt offen: es zu schließen, bräche sie ab.
    if (keineLaeuft()) {
      try {
        tor.altesFensterSchliessen()
      } catch (fehler: Exception) {
        if (fehler is CancellationException) throw fehler
        // Gezahlt wird trotzdem; schlimmstenfalls endet die Zahlung an der Wache.
      }
    }
    synchronized(haltSperre) { if (laufend++ == 0) halt.an() }
    val waechter = bereich.launch {
      delay(wache)
      melde(ttpRoh("zeitAbgelaufen", null, karte.get()))
      delay(nachfrist)
      nichtMehrLaufend()
    }
    try {
      tor.zahlen(auftrag.betragCent, auftrag.fremdKennung, key).collect { e ->
        // Kartenziffern kennt das SDK erst, wenn es die Karte gelesen hat.
        if (e.ausgabe()?.endziffern?.any { it.isDigit() } == true) karte.set(true)
        when (e) {
          TtpEreignis.KarteGesehen -> karte.set(true)
          is TtpEreignis.Fertig -> ende(e, "fertig", erfolg = true)
          is TtpEreignis.Geschlossen -> ende(e, "geschlossen", erfolg = true)
          is TtpEreignis.Gescheitert -> {
            pruefe(e.code)
            ende(e, "gescheitert", code = e.code)
          }
          is TtpEreignis.Abgebrochen -> ende(e, "abgebrochen")
          is TtpEreignis.Unbekannt -> ende(e, "unbekannt")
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
      if (neuStarten.get()) TtpStart.neustartVormerken()
      nichtMehrLaufend()
    }
  }

  /** Ob gerade keine Zahlung über das SDK läuft. */
  internal fun keineLaeuft(): Boolean = synchronized(haltSperre) { laufend == 0 }

  internal fun zuruecksetzen() {
    wache = WACHE
    nachfrist = NACHFRIST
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
