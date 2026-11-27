package com.kreiseck.sumup

import android.content.Context

/**
 * Höchstens ein Start des SumUp-SDK je Prozess.
 *
 * `SumUpState.init` baut den inneren Zustand des SDK jedes Mal neu auf; die
 * Anmeldung, die das SDK nur im Speicher hält, ist danach weg (Gerätetest
 * 27.11.2026, A54: nach einer neuen Engine meldete die nächste Zahlung
 * „nicht angemeldet“). Ein zweiter Start während einer laufenden Zahlung träfe
 * zudem deren Zustand. Darum startet nur der erste Aufruf – ob vom Prozessbeginn
 * ([SumupStart]) oder von `starten` einer beliebigen Engine.
 */
internal object SdkStart {
  @Volatile
  private var gestartet = false

  /** Startet das SDK, falls in diesem Prozess noch nicht geschehen; wirft, wenn der Start scheitert. */
  @Synchronized
  fun einmal(context: Context, sdk: SdkTor) {
    if (gestartet) return
    sdk.init(context.applicationContext)
    gestartet = true
  }

  internal fun zuruecksetzen() {
    gestartet = false
  }
}
