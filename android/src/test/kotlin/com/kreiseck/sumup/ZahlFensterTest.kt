package com.kreiseck.sumup

import android.app.ActivityManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadow.api.Shadow
import org.robolectric.shadows.ShadowAppTask

@RunWith(RobolectricTestRunner::class)
class ZahlFensterTest {
  private val context: Context get() = ApplicationProvider.getApplicationContext()

  private fun aufgabe(klasse: String?): ActivityManager.AppTask {
    val info = ActivityManager.RecentTaskInfo()
    info.baseIntent = Intent().apply { klasse?.let { component = ComponentName("app", it) } }
    return ShadowAppTask.newInstance().also { schatten(it).setTaskInfo(info) }
  }

  private fun schatten(a: ActivityManager.AppTask): ShadowAppTask = Shadow.extract(a)

  private fun setze(vararg a: ActivityManager.AppTask) =
    shadowOf(context.getSystemService(ActivityManager::class.java)).setAppTasks(a.toList())

  @Test
  fun `schliesst nur die Aufgabe des Zahlfensters`() {
    val app = aufgabe("app.MainActivity")
    val zahlung = aufgabe("sdk.PaymentActivity")
    val ohne = aufgabe(null)
    setze(app, zahlung, ohne)
    runBlocking { ZahlFenster.schliessen(context, "sdk.PaymentActivity", warten = 50) }
    assertTrue(schatten(zahlung).isFinishedAndRemoved)
    assertFalse(schatten(app).isFinishedAndRemoved)
    assertFalse(schatten(ohne).isFinishedAndRemoved)
  }

  @Test
  fun `wartet hoechstens die Frist, bis das Fenster weg ist`() {
    setze(aufgabe("sdk.PaymentActivity"))
    val beginn = System.nanoTime()
    runBlocking { ZahlFenster.schliessen(context, "sdk.PaymentActivity", warten = 200) }
    assertTrue((System.nanoTime() - beginn) / 1_000_000 in 200..2_000)
  }

  @Test
  fun `ohne altes Fenster wird nicht gewartet`() {
    setze(aufgabe("app.MainActivity"))
    val beginn = System.nanoTime()
    runBlocking { ZahlFenster.schliessen(context, "sdk.PaymentActivity", warten = 5_000) }
    assertTrue((System.nanoTime() - beginn) / 1_000_000 < 1_000)
  }
}
