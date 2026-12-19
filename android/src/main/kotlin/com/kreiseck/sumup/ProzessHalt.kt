package com.kreiseck.sumup

import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.IBinder

/**
 * Hält den App-Prozess wach, solange das Tap-to-Pay-SDK kassiert.
 *
 * Das SDK zeigt die Kartenseite in seinem eigenen Prozess. Der App-Prozess hat dann keine sichtbare
 * Activity mehr und wird nach gut einer Minute eingefroren (Cached-Apps-Freezer ab Android 14).
 * Ruft das SDK danach synchron in den App-Prozess – mit dem Ergebnis, auch nach Abbruch oder
 * Ablauf –, beendet Android beide Prozesse („Sync transaction while frozen“) und das Ergebnis ist
 * verloren. Ein gestarteter Dienst hält den Prozess aus diesem Zustand heraus.
 */
internal interface ProzessHalt {
  fun an()

  fun aus()
}

internal object KeinHalt : ProzessHalt {
  override fun an() {}

  override fun aus() {}
}

/** Startet und beendet [TapToPayHaltDienst]. Verweigert Android den Start, zahlt es trotzdem. */
internal class DienstHalt(private val kontext: Context) : ProzessHalt {
  override fun an() {
    try {
      kontext.startService(Intent(kontext, TapToPayHaltDienst::class.java))
    } catch (_: RuntimeException) {
    }
  }

  override fun aus() {
    try {
      kontext.stopService(Intent(kontext, TapToPayHaltDienst::class.java))
    } catch (_: RuntimeException) {
    }
  }
}

/** Tut nichts; dass er läuft, genügt. Im Manifest nur mit Tap to Pay. */
internal class TapToPayHaltDienst : Service() {
  override fun onBind(intent: Intent?): IBinder? = null

  override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int = START_NOT_STICKY
}
