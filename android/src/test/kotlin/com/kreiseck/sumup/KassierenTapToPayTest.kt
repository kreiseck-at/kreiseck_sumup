package com.kreiseck.sumup

import android.app.Activity
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import io.flutter.embedding.engine.plugins.activity.ActivityPluginBinding
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mockito
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class KassierenTapToPayTest {
  private val sdk = FalschesSdkTor()
  private val context: Context get() = ApplicationProvider.getApplicationContext()
  private val auftrag = ZahlAuftrag(1250, "EUR", "K-1", ZahlWeg.TAP_TO_PAY)

  @Before
  fun vorbereiten() {
    Vorgaenge.zuruecksetzen()
    KreiseckSumupPlugin.zuruecksetzen()
    SdkStart.zuruecksetzen()
  }

  @After
  fun aufraeumen() {
    Vorgaenge.zuruecksetzen()
    KreiseckSumupPlugin.zuruecksetzen()
    SdkStart.zuruecksetzen()
  }

  private fun plugin(eingebaut: Boolean, mitActivity: Boolean = true): KreiseckSumupPlugin {
    val p = KreiseckSumupPlugin(sdk, ttpEingebaut = eingebaut)
    p.kontext = context
    p.starten("key")
    if (mitActivity) {
      val b = Mockito.mock(ActivityPluginBinding::class.java)
      Mockito.`when`(b.activity).thenReturn(Robolectric.buildActivity(Activity::class.java).get())
      p.onAttachedToActivity(b)
    }
    return p
  }

  @Test
  fun `ohne eingebautes SDK nie eine Leserzahlung`() = runBlocking {
    val roh = plugin(eingebaut = false).kassieren(auftrag)
    assertEquals("nichtEingebaut", roh.ttpEreignis)
    assertFalse(roh.ttpKarteGesehen)
    assertFalse(roh.ohneErgebnis)
    assertFalse("Leser geöffnet", sdk.aufrufe.contains("kassierenOeffnen"))
  }

  @Test
  fun `ohne eingebautes SDK und ohne Activity trotzdem nichtEingebaut`() = runBlocking {
    val roh = plugin(eingebaut = false, mitActivity = false).kassieren(auftrag)
    assertEquals("nichtEingebaut", roh.ttpEreignis)
    assertFalse(roh.keinFenster)
    assertFalse(sdk.aufrufe.contains("kassierenOeffnen"))
  }
}
