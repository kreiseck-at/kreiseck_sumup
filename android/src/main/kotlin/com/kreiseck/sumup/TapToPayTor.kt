package com.kreiseck.sumup

import android.content.Context
import kotlinx.coroutines.flow.Flow

/** Ausgabe einer Tap-to-Pay-Zahlung, ohne Betrag und ohne Kennung (das SDK meldet beides nicht). */
internal data class TtpAusgabe(
  val txCode: String?,
  val serverId: String?,
  val kartentyp: String?,
  val endziffern: String?,
  val haendler: String?,
  val schema: String?,
)

/** Ereignisse einer Tap-to-Pay-Zahlung, auf das reduziert, was die Einstufung braucht. */
internal sealed interface TtpEreignis {
  /** Die Karte wurde gelesen (CardPresented). */
  object KarteGesehen : TtpEreignis
  data class Fertig(val aus: TtpAusgabe) : TtpEreignis
  data class Geschlossen(val aus: TtpAusgabe) : TtpEreignis
  data class Gescheitert(val aus: TtpAusgabe?, val code: Int?) : TtpEreignis
  data class Abgebrochen(val aus: TtpAusgabe?) : TtpEreignis
  data class Unbekannt(val aus: TtpAusgabe?) : TtpEreignis
}

internal fun TtpEreignis.ausgabe(): TtpAusgabe? = when (this) {
  TtpEreignis.KarteGesehen -> null
  is TtpEreignis.Fertig -> aus
  is TtpEreignis.Geschlossen -> aus
  is TtpEreignis.Gescheitert -> aus
  is TtpEreignis.Abgebrochen -> aus
  is TtpEreignis.Unbekannt -> aus
}

/** Fehler des SDK mit seinem Code; der Text bleibt leer, damit nie ein Token hineingerät. */
internal class TtpFehler(val code: Int?) : Exception()

/**
 * Dünne Schicht über dem Tap-to-Pay-SDK. Nur die Fassung im Quellsatz `mitTapToPay`
 * fasst das SDK an; alles andere spricht nur diese Schnittstelle.
 */
internal interface TapToPayTor {
  /** Startet das SDK; Fehler als [TtpFehler]. */
  suspend fun init(token: () -> String): Result<Unit>

  /** Schließt ein Fenster des SDK, das von einer beendeten Zahlung übrig ist. */
  suspend fun altesFensterSchliessen()

  /** Startet eine Zahlung; wirft [TtpFehler]. */
  fun zahlen(betragCent: Long, fremdKennung: String, key: String): Flow<TtpEreignis>

  suspend fun beenden(): Result<Unit>
}

/** Erzeugt das Tor, wenn das SDK eingebaut ist und das Gerät es tragen kann. */
internal typealias TapToPayErzeuger = (Context) -> TapToPayTor?
