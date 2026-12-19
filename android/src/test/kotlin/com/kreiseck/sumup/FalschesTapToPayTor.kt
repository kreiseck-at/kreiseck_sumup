package com.kreiseck.sumup

import kotlin.coroutines.suspendCoroutine
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow

/** Tor ohne SDK: zählt Aufrufe, liefert vorgegebene Ergebnisse. */
internal class FalschesTapToPayTor : TapToPayTor {
  val aufrufe = mutableListOf<String>()
  var initFehler: TtpFehler? = null
  var tokenBeimInit: String? = null

  /** init kehrt nie zurück und lässt sich nicht abbrechen. */
  var initHaengt = false

  /** beenden kehrt nie zurück und lässt sich nicht abbrechen. */
  var beendenHaengt = false
  var zahlung: (Long, String, String) -> Flow<TtpEreignis> = { _, _, _ -> emptyFlow() }

  /** So oft meldet init nach einem beenden noch „schon gestartet“ (107): das echte SDK fährt verzögert herunter. */
  var nachBeendenNochGestartet = 0
  private var nochGestartet = 0

  override suspend fun init(token: () -> String): Result<Unit> {
    aufrufe += "init"
    if (initHaengt) suspendCoroutine<Unit> { }
    if (nochGestartet > 0) {
      nochGestartet--
      return Result.failure(TtpFehler(107))
    }
    initFehler?.let { return Result.failure(it) }
    tokenBeimInit = token()
    return Result.success(Unit)
  }

  /** Wie viele Zahlungen schon begonnen hatten, als ein altes Fenster geschlossen wurde. */
  val fensterZu = mutableListOf<Int>()
  var fensterFehler: RuntimeException? = null

  override suspend fun altesFensterSchliessen() {
    fensterZu += aufrufe.count { it == "zahlen" }
    fensterFehler?.let { throw it }
  }

  override fun zahlen(betragCent: Long, fremdKennung: String, key: String): Flow<TtpEreignis> {
    aufrufe += "zahlen"
    return zahlung(betragCent, fremdKennung, key)
  }

  override suspend fun beenden(): Result<Unit> {
    aufrufe += "beenden"
    if (beendenHaengt) suspendCoroutine<Unit> { }
    nochGestartet = nachBeendenNochGestartet
    return Result.success(Unit)
  }
}
