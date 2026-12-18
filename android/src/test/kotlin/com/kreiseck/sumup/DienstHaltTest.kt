package com.kreiseck.sumup

import android.app.Application
import android.content.ContextWrapper
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

@RunWith(RobolectricTestRunner::class)
class DienstHaltTest {
  private val app: Application get() = ApplicationProvider.getApplicationContext()

  @Test
  fun `an startet den Haltedienst und aus beendet ihn`() {
    val halt = DienstHalt(app)
    halt.an()
    assertEquals(TapToPayHaltDienst::class.java.name, shadowOf(app).nextStartedService?.component?.className)
    halt.aus()
    assertEquals(TapToPayHaltDienst::class.java.name, shadowOf(app).nextStoppedService?.component?.className)
  }

  @Test
  fun `darf Android den Dienst nicht starten, laeuft die Zahlung ohne Halt weiter`() {
    val verweigert = object : ContextWrapper(app) {
      override fun startService(service: Intent?) = throw IllegalStateException("Hintergrund")
      override fun stopService(name: Intent?) = throw IllegalStateException("Hintergrund")
    }
    val halt = DienstHalt(verweigert)
    halt.an()
    halt.aus()
    assertNull(shadowOf(app).nextStartedService)
  }

  @Test
  fun `der Haltedienst bindet nicht und startet nach dem Prozessende nicht neu`() {
    val dienst = TapToPayHaltDienst()
    assertNull(dienst.onBind(Intent()))
    assertEquals(android.app.Service.START_NOT_STICKY, dienst.onStartCommand(null, 0, 1))
  }
}
