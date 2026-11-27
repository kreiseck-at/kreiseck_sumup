package com.kreiseck.sumup

import android.app.Application
import android.content.Context
import android.util.Log
import androidx.startup.Initializer

/**
 * Startet das SumUp-SDK gleich beim Prozessbeginn, wo SumUp schon benutzt wurde.
 * Android stellt ein offenes SumUp-Fenster nach dem Ende des Prozesses in einem
 * neuen Prozess wieder her; ist das SDK dort nicht gestartet, stürzt das Fenster
 * ab. Außerdem rückt [SumupRandabstand] die SumUp-Fenster unter den Systemleisten
 * ein. Nichts davon darf den Start der App je stören: jede Ausnahme wird geschluckt.
 */
class SumupStart : Initializer<Unit> {
  override fun create(context: Context) {
    try {
      (context.applicationContext as? Application)?.registerActivityLifecycleCallbacks(SumupRandabstand)
    } catch (fehler: Throwable) {
      Log.w(TAG, "Randabstand der SumUp-Fenster nicht eingerichtet")
    }
    try {
      if (SumupSpeicher.benutzt(context)) SdkStart.einmal(context, EchtesSdkTor())
    } catch (fehler: Throwable) {
      Log.w(TAG, "SumUp-SDK beim Start nicht gestartet")
    }
  }

  override fun dependencies(): List<Class<out Initializer<*>>> = emptyList()

  private companion object {
    const val TAG = "KreiseckSumup"
  }
}
