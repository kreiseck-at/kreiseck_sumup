package com.kreiseck.sumup

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Zahlungen über Tap to Pay. Läuft prozessweit und wird nie vom Aufrufer abgebrochen: das Geld
 * kann fließen, auch wenn die Engine weg ist. Geantwortet wird genau einmal, beim ersten
 * Endereignis; danach wird der Flow still zu Ende gesammelt.
 */
internal object TtpZahlung {
  private val bereich = CoroutineScope(SupervisorJob() + Dispatchers.IO)

  /**
   * [vorher] läuft im selben Bereich vor der Zahlung; liefert es ein Ergebnis, zahlt das SDK nicht
   * und dieses Ergebnis ist die Antwort.
   */
  fun starten(
    tor: TapToPayTor,
    auftrag: ZahlAuftrag,
    key: String,
    vorher: suspend () -> ZahlungRoh? = { null },
    antwort: (ZahlungRoh) -> Unit,
  ) {
    bereich.launch {
      val frueh = try {
        vorher()
      } catch (fehler: CancellationException) {
        throw fehler
      } catch (fehler: Throwable) {
        ttpRoh("ausnahme", null, false, code = (fehler as? TtpFehler)?.code)
      }
      if (frueh != null) {
        antwort(frueh)
        return@launch
      }
      zahlen(tor, auftrag, key, antwort)
    }
  }

  private suspend fun zahlen(tor: TapToPayTor, auftrag: ZahlAuftrag, key: String, antwort: (ZahlungRoh) -> Unit) {
    var karte = false
    var beantwortet = false
    fun melde(roh: ZahlungRoh) {
      if (beantwortet) return
      beantwortet = true
      antwort(roh)
    }
    try {
      tor.zahlen(auftrag.betragCent, auftrag.fremdKennung, key).collect { e ->
        when (e) {
          TtpEreignis.KarteGesehen -> karte = true
          is TtpEreignis.Fertig -> melde(ttpRoh("fertig", e.aus, karte, erfolg = true))
          is TtpEreignis.Geschlossen -> melde(ttpRoh("geschlossen", e.aus, karte, erfolg = true))
          is TtpEreignis.Gescheitert -> melde(ttpRoh("gescheitert", e.aus, karte, code = e.code))
          is TtpEreignis.Abgebrochen -> melde(ttpRoh("abgebrochen", e.aus, karte))
          is TtpEreignis.Unbekannt -> melde(ttpRoh("unbekannt", e.aus, karte))
        }
      }
      melde(ttpRoh("ohneEreignis", null, karte))
    } catch (fehler: CancellationException) {
      melde(ttpRoh("ausnahme", null, karte))
      throw fehler
    } catch (fehler: Throwable) {
      melde(ttpRoh("ausnahme", null, karte, code = (fehler as? TtpFehler)?.code))
    }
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
