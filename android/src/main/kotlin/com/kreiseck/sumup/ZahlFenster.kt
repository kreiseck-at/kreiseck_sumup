package com.kreiseck.sumup

import android.app.ActivityManager
import android.content.Context
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Das SDK öffnet sein Zahlfenster in einer eigenen Aufgabe (Task). Verlässt der Händler es über den Startbildschirm,
 * bricht das SDK die Zahlung ab (Code 1023), das Fenster bleibt aber mit dem alten Hinweis stehen. Beim nächsten
 * Kassieren holte Android nur dieses Fenster nach vorne: das SDK bekäme die neue Zahlung nie und meldete kein Ende
 * (Gerätetest 19.12.2026).
 */
internal object ZahlFenster {
  /** So lange wird gewartet, bis Android die alte Aufgabe entfernt hat. */
  const val WARTEN = 2_000L

  suspend fun schliessen(context: Context, klasse: String, warten: Long = WARTEN) {
    val verwaltung = context.getSystemService(ActivityManager::class.java) ?: return
    val alte = offene(verwaltung, klasse)
    if (alte.isEmpty()) return
    alte.forEach { it.finishAndRemoveTask() }
    withTimeoutOrNull(warten) { while (offene(verwaltung, klasse).isNotEmpty()) delay(50) }
  }

  private fun offene(verwaltung: ActivityManager, klasse: String): List<ActivityManager.AppTask> =
    verwaltung.appTasks.filter {
      try {
        it.taskInfo.baseIntent.component?.className == klasse
      } catch (fehler: IllegalArgumentException) {
        false // Die Aufgabe ist inzwischen weg.
      }
    }
}
