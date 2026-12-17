package com.kreiseck.sumup

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow

/** Tor ohne SDK: zählt Aufrufe, liefert vorgegebene Ergebnisse. */
internal class FalschesTapToPayTor : TapToPayTor {
  val aufrufe = mutableListOf<String>()
  var initFehler: TtpFehler? = null
  var tokenBeimInit: String? = null
  var zahlung: (Long, String, String) -> Flow<TtpEreignis> = { _, _, _ -> emptyFlow() }

  override suspend fun init(token: () -> String): Result<Unit> {
    aufrufe += "init"
    initFehler?.let { return Result.failure(it) }
    tokenBeimInit = token()
    return Result.success(Unit)
  }

  override fun zahlen(betragCent: Long, fremdKennung: String, key: String): Flow<TtpEreignis> {
    aufrufe += "zahlen"
    return zahlung(betragCent, fremdKennung, key)
  }

  override suspend fun beenden(): Result<Unit> {
    aufrufe += "beenden"
    return Result.success(Unit)
  }
}
