package com.kreiseck.sumup

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class SumupSpeicherTest {
  private val context: Context get() = ApplicationProvider.getApplicationContext()

  private fun prefs() = context.getSharedPreferences("kaching_user_preferences", Context.MODE_PRIVATE)

  @Test
  fun `leerer Speicher gibt anmeldung false`() {
    prefs().edit().clear().commit()
    val stand = SumupSpeicher.stand(context)
    assertTrue(stand.lesbar)
    assertFalse(stand.anmeldung)
    assertNull(stand.haendler)
    assertNull(stand.leser)
  }

  @Test
  fun `user lastMid und reader name werden gelesen`() {
    prefs().edit().clear()
      .putString("user.lastMid", " MABC1234 ")
      .putBoolean("reader.first_setup_completed", true)
      .putString("reader.name", "Air 1234")
      .commit()
    val stand = SumupSpeicher.stand(context)
    assertTrue(stand.anmeldung)
    assertEquals("MABC1234", stand.haendler)
    assertEquals("Air 1234", stand.leser)
  }

  @Test
  fun `reader name ohne first_setup_completed zaehlt nicht`() {
    prefs().edit().clear().putString("reader.name", "Air 1234").commit()
    assertNull(SumupSpeicher.stand(context).leser)
  }

  @Test
  fun `vergessen leert den Speicher`() {
    prefs().edit().clear().putString("user.lastMid", "MABC1234").commit()
    SumupSpeicher.vergessen(context)
    assertFalse(SumupSpeicher.benutzt(context))
    assertFalse(SumupSpeicher.stand(context).anmeldung)
  }
}
