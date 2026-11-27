package com.kreiseck.sumup

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * Das SDK baut bei jedem `SumUpState.init` seinen inneren Zustand neu auf und
 * verliert dabei die Anmeldung (Gerätetest 27.11.2026, A54). Darum höchstens ein
 * Start je Prozess – auch über eine neue Engine und nach dem Start beim Prozessbeginn.
 */
@RunWith(RobolectricTestRunner::class)
class SdkStartTest {
  private val sdk = FalschesSdkTor()
  private val context: Context get() = ApplicationProvider.getApplicationContext()

  private fun plugin(): KreiseckSumupPlugin = KreiseckSumupPlugin(sdk).also { it.kontext = context }

  private fun starts(): Int = sdk.aufrufe.count { it == "init" }

  @Before
  fun vorbereiten() {
    SdkStart.zuruecksetzen()
    KreiseckSumupPlugin.zuruecksetzen()
  }

  @After
  fun aufraeumen() {
    SdkStart.zuruecksetzen()
    KreiseckSumupPlugin.zuruecksetzen()
  }

  @Test
  fun `starten zweimal startet das SDK nur einmal`() {
    val p = plugin()
    assertTrue(p.starten("key"))
    assertTrue(p.starten("key"))
    assertEquals(1, starts())
  }

  @Test
  fun `starten einer neuen Engine startet das SDK nicht neu`() {
    assertTrue(plugin().starten("key"))
    assertTrue(plugin().starten("key"))
    assertEquals(1, starts())
  }

  @Test
  fun `starten nach dem Start beim Prozessbeginn startet das SDK nicht neu`() {
    SdkStart.einmal(context, sdk)
    assertTrue(plugin().starten("key"))
    assertEquals(1, starts())
  }

  @Test
  fun `starten mit anderem Key nach dem Start gibt false`() {
    val p = plugin()
    assertTrue(p.starten("key"))
    assertFalse(p.starten("anderer"))
    assertTrue(p.istGestartet())
    assertEquals(1, starts())
  }

  @Test
  fun `starten mit leerem Key gibt false und startet nichts`() {
    assertFalse(plugin().starten(""))
    assertFalse(plugin().istGestartet())
    assertEquals(0, starts())
  }

  @Test
  fun `scheitert der Start, versucht der naechste es wieder`() {
    sdk.initFehler = IllegalStateException("kaputt")
    assertFalse(plugin().starten("key"))
    assertFalse(plugin().istGestartet())
    sdk.initFehler = null
    assertTrue(plugin().starten("key"))
    assertEquals(2, starts())
  }
}
