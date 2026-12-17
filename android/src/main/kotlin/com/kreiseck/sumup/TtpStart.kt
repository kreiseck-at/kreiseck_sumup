package com.kreiseck.sumup

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Höchstens ein Start des Tap-to-Pay-SDK je Prozess. Ein gescheiterter Start wird nicht
 * gemerkt; der nächste Stand versucht es neu. Das SDK-Objekt lebt ebenso je Prozess: eine neue
 * Flutter-Engine muss dasselbe, schon gestartete Objekt nutzen.
 */
internal object TtpStart {
  /** Das SDK meldet: schon gestartet. */
  const val SCHON_GESTARTET = 107

  private val sperre = Mutex()

  @Volatile
  private var gestartet = false
  private var torSpeicher: TapToPayTor? = null

  /** Das SDK-Objekt dieses Prozesses; `null`, wenn es sich nicht erzeugen lässt. */
  @Synchronized
  fun tor(erzeugen: () -> TapToPayTor?): TapToPayTor? {
    torSpeicher?.let { return it }
    return try {
      erzeugen()?.also { torSpeicher = it }
    } catch (fehler: Throwable) {
      null
    }
  }

  val istGestartet: Boolean get() = gestartet

  suspend fun sicherstellen(tor: TapToPayTor, halter: TokenHalter): Result<Unit> = sperre.withLock {
    if (gestartet) return@withLock Result.success(Unit)
    val ergebnis = withContext(Dispatchers.IO) {
      try {
        tor.init { halter.zugriff() }
      } catch (fehler: Exception) {
        Result.failure(fehler as? TtpFehler ?: TtpFehler(null))
      }
    }
    val code = (ergebnis.exceptionOrNull() as? TtpFehler)?.code
    if (ergebnis.isSuccess || code == SCHON_GESTARTET) {
      gestartet = true
      Result.success(Unit)
    } else {
      Result.failure(ergebnis.exceptionOrNull() as? TtpFehler ?: TtpFehler(null))
    }
  }

  suspend fun beenden(tor: TapToPayTor) {
    sperre.withLock {
      if (!gestartet) return@withLock
      try {
        tor.beenden()
      } catch (fehler: Exception) {
        // Beenden räumt nur auf; der nächste Start versucht es ohnehin neu.
      }
      gestartet = false
    }
  }

  @Synchronized
  internal fun zuruecksetzen() {
    gestartet = false
    torSpeicher = null
  }
}
