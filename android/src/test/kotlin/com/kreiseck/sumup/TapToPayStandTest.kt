package com.kreiseck.sumup

import android.content.Context
import android.content.pm.PackageManager
import android.nfc.NfcAdapter
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowNfcAdapter

@RunWith(RobolectricTestRunner::class)
class TapToPayStandTest {
  private val sdk = FalschesSdkTor()
  private val tor = FalschesTapToPayTor()
  private var erzeugt = 0
  private var geholt = 0
  private var token: TokenRoh? = TokenRoh("tok-geheim", null)
  private val context: Context get() = ApplicationProvider.getApplicationContext()
  private val halter = TokenHalter(
    holen = { geholt++; token },
    aufHauptthread = { false },
    holOrt = Dispatchers.Unconfined,
  )
  private lateinit var plugin: KreiseckSumupPlugin

  @Before
  fun vorbereiten() {
    TtpStart.zuruecksetzen()
    nfc(vorhanden = true, an = true)
    plugin = KreiseckSumupPlugin(sdk, { erzeugt++; tor }, true, halter)
    plugin.kontext = context
    plugin.tapToPayQuelle(true)
  }

  @After
  fun aufraeumen() {
    TtpStart.zuruecksetzen()
  }

  private fun nfc(vorhanden: Boolean, an: Boolean) {
    shadowOf(context.packageManager).setSystemFeature(PackageManager.FEATURE_NFC, vorhanden)
    ShadowNfcAdapter.setNfcHardwareExists(vorhanden)
    if (vorhanden) shadowOf(NfcAdapter.getDefaultAdapter(context)).setEnabled(an)
  }

  private fun stand() = runBlocking { plugin.tapToPayStand() }

  @Test
  fun `nicht eingebaut`() {
    val p = KreiseckSumupPlugin(sdk, { erzeugt++; tor }, false, halter)
    p.kontext = context
    val r = runBlocking { p.tapToPayStand() }
    assertFalse(r.eingebaut)
    assertEquals(0, erzeugt)
  }

  @Test
  @Config(sdk = [26])
  fun `Android 8 ist zu alt und erzeugt kein Tor`() {
    val r = stand()
    assertTrue(r.eingebaut)
    assertEquals("osZuAlt", r.androidGrund)
    assertEquals(0, erzeugt)
    assertTrue(tor.aufrufe.isEmpty())
  }

  @Test
  fun `ohne NFC`() {
    nfc(vorhanden = false, an = false)
    assertEquals("keinNfc", stand().androidGrund)
    assertTrue(tor.aufrufe.isEmpty())
  }

  @Test
  fun `NFC aus`() {
    nfc(vorhanden = true, an = false)
    assertEquals("nfcAus", stand().androidGrund)
    assertTrue(tor.aufrufe.isEmpty())
  }

  @Test
  fun `ohne Token-Quelle`() {
    plugin.tapToPayQuelle(false)
    assertEquals("keinToken", stand().androidGrund)
    assertTrue(tor.aufrufe.isEmpty())
  }

  @Test
  fun `Quelle liefert keinen Token`() {
    token = null
    assertEquals("keinToken", stand().androidGrund)
    assertTrue(tor.aufrufe.isEmpty())
  }

  @Test
  fun `init scheitert mit 302`() {
    tor.initFehler = TtpFehler(302)
    val r = stand()
    assertEquals("init", r.androidGrund)
    assertEquals(302L, r.androidCode)
    assertNull(r.verfuegbar)
  }

  @Test
  fun `bereit und zweiter Stand startet nicht erneut`() {
    val r = stand()
    assertEquals(true, r.verfuegbar)
    assertEquals(true, r.aktiviert)
    assertNull(r.androidGrund)
    assertEquals("tok-geheim", tor.tokenBeimInit)
    stand()
    assertEquals(listOf("init"), tor.aufrufe)
  }

  @Test
  fun `haengender Start beim Stand endet nach der Frist`() {
    TtpStart.frist = 200
    tor.initHaengt = true
    val r = stand()
    assertEquals("init", r.androidGrund)
    assertNull(r.androidCode)
  }

  @Test
  fun `107 gilt als gestartet`() {
    tor.initFehler = TtpFehler(107)
    assertEquals(true, stand().verfuegbar)
    tor.initFehler = null
    stand()
    assertEquals(listOf("init"), tor.aufrufe)
  }

  @Test
  fun `gescheiterter Start wird nicht gemerkt`() {
    tor.initFehler = TtpFehler(105)
    stand()
    tor.initFehler = null
    assertEquals(true, stand().verfuegbar)
    assertEquals(listOf("init", "init"), tor.aufrufe)
  }

  @Test
  fun `neue Engine nutzt dasselbe SDK-Objekt und startet nicht erneut`() {
    stand()
    val zweite = KreiseckSumupPlugin(sdk, { erzeugt++; FalschesTapToPayTor() }, true, halter)
    zweite.kontext = context
    zweite.tapToPayQuelle(true)
    assertEquals(true, runBlocking { zweite.tapToPayStand() }.verfuegbar)
    runBlocking { zweite.abmelden() }
    assertEquals(1, erzeugt)
    assertEquals(listOf("init", "beenden"), tor.aufrufe)
  }

  @Test
  fun `Aktivieren ist auf Android der Stand`() {
    val r = runBlocking { plugin.tapToPayAktivieren() }
    assertEquals(true, r.verfuegbar)
  }

  @Test
  fun `vergessen beendet das SDK und leert den Token`() {
    stand()
    runBlocking { plugin.vergessen() }
    assertEquals(listOf("init", "beenden"), tor.aufrufe)
    val vorher = geholt
    stand()
    assertEquals(listOf("init", "beenden", "init"), tor.aufrufe)
    assertEquals(vorher + 1, geholt)
  }

  @Test
  fun `nach dem Beenden wartet der Start, bis das SDK wirklich beendet ist`() {
    TtpStart.pause = 1
    stand()
    tor.nachBeendenNochGestartet = 2
    runBlocking { plugin.vergessen() }
    assertEquals(true, stand().verfuegbar)
    assertEquals(listOf("init", "beenden", "init", "init", "init"), tor.aufrufe)
  }

  @Test
  fun `meldet das SDK nach dem Beenden zu lange 107, gilt es wie bisher als gestartet`() {
    TtpStart.pause = 1
    TtpStart.nachBeendenWarten = 50
    stand()
    tor.nachBeendenNochGestartet = Int.MAX_VALUE
    runBlocking { plugin.vergessen() }
    assertEquals(true, stand().verfuegbar)
    assertTrue(tor.aufrufe.count { it == "init" } > 2)
    val bisher = tor.aufrufe.size
    stand()
    assertEquals(bisher, tor.aufrufe.size)
  }

  @Test
  fun `abmelden beendet das SDK`() {
    stand()
    runBlocking { plugin.abmelden() }
    assertEquals(listOf("init", "beenden"), tor.aufrufe)
  }

  @Test
  fun `haengendes Beenden haelt das Abmelden nicht fest und startet nie daneben`() {
    stand()
    TtpStart.frist = 200
    tor.beendenHaengt = true
    val vorher = geholt
    // Eigener Bereich: ein Abmelden, das nie zurückkehrt, soll den Test scheitern lassen, nicht anhalten.
    val abmelden = CoroutineScope(Dispatchers.IO).async { plugin.abmelden() }
    runBlocking { withTimeout(3_000) { abmelden.await() } }
    // Solange das Beenden hängt, beginnt kein Start: er käme dem Herunterfahren in die Quere.
    val r = stand()
    assertEquals("init", r.androidGrund)
    assertEquals(listOf("init", "beenden"), tor.aufrufe)
    // Der Token ist trotzdem weg.
    assertEquals(vorher + 1, geholt)
  }

  @Test
  fun `neu gesetzte Quelle leert den Token`() {
    // Eine Stunde gültig: ohne Leeren holte auffrischen nicht neu.
    token = TokenRoh("tok-geheim", System.currentTimeMillis() + 3_600_000)
    stand()
    val vorher = geholt
    runBlocking { halter.auffrischen() }
    assertEquals(vorher, geholt)
    plugin.tapToPayQuelle(true)
    runBlocking { halter.auffrischen() }
    assertEquals(vorher + 1, geholt)
  }

  @Test
  fun `Quelle weg leert den Token`() {
    stand()
    val vorher = geholt
    plugin.tapToPayQuelle(false)
    plugin.tapToPayQuelle(true)
    runBlocking { halter.auffrischen() }
    assertEquals(vorher + 1, geholt)
  }
}
