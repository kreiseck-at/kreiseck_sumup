package com.kreiseck.sumup

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import io.flutter.embedding.engine.plugins.FlutterPlugin
import io.flutter.embedding.engine.plugins.activity.ActivityPluginBinding
import io.flutter.plugin.common.BinaryMessenger
import java.math.BigDecimal
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mockito
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class KassierenTest {
  private val sdk = FalschesSdkTor()
  private val plugin = KreiseckSumupPlugin(sdk)
  private val context: Context get() = ApplicationProvider.getApplicationContext()
  private val auftrag = ZahlAuftrag(1250, "EUR", "K-1", ZahlWeg.LESER)

  @Before
  fun vorbereiten() {
    Vorgaenge.zuruecksetzen()
    KreiseckSumupPlugin.zuruecksetzen()
    SdkStart.zuruecksetzen()
    plugin.kontext = context
  }

  @After
  fun aufraeumen() {
    Vorgaenge.zuruecksetzen()
    KreiseckSumupPlugin.zuruecksetzen()
    SdkStart.zuruecksetzen()
  }

  private fun mitActivity() {
    plugin.starten("key")
    val b = Mockito.mock(ActivityPluginBinding::class.java)
    Mockito.`when`(b.activity).thenReturn(Robolectric.buildActivity(Activity::class.java).get())
    plugin.onAttachedToActivity(b)
  }

  private fun ergebnis(code: Int) = Intent().also { it.putExtra(RESULT_CODE_SCHLUESSEL, code) }

  @Test
  fun `ohne Activity keinFenster`() = runBlocking {
    plugin.starten("key")
    val roh = plugin.kassieren(auftrag)
    assertTrue(roh.keinFenster)
    assertFalse(sdk.aufrufe.contains("kassierenOeffnen"))
  }

  @Test
  fun `zweites kassieren gibt laeuftSchon und oeffnet nichts`() = runBlocking {
    mitActivity()
    val erste = async(start = CoroutineStart.UNDISPATCHED) { plugin.kassieren(auftrag) }
    assertEquals(1, sdk.aufrufe.count { it == "kassierenOeffnen" })
    val zweite = plugin.kassieren(auftrag)
    assertTrue(zweite.laeuftSchon)
    assertEquals(1, sdk.aufrufe.count { it == "kassierenOeffnen" })
    plugin.onActivityResult(0x5303, Activity.RESULT_OK, ergebnis(1))
    assertEquals(1L, erste.await().androidCode)
  }

  @Test
  fun `Ergebnis nach onDetachedFromEngine wird per spaetesErgebnis geliefert genau einmal`() = runBlocking {
    mitActivity()
    val lauf = async(start = CoroutineStart.UNDISPATCHED) { plugin.kassieren(auftrag) }
    val engine = Mockito.mock(FlutterPlugin.FlutterPluginBinding::class.java)
    Mockito.`when`(engine.binaryMessenger).thenReturn(Mockito.mock(BinaryMessenger::class.java))
    plugin.onDetachedFromEngine(engine)
    assertTrue(plugin.onActivityResult(0x5303, Activity.RESULT_OK, ergebnis(2)))
    val roh = plugin.spaetesErgebnis("K-1")
    assertNotNull(roh)
    assertEquals(2L, roh?.androidCode)
    assertNull(plugin.spaetesErgebnis("K-1"))
    // Der Aufrufer der weggefallenen Engine kommt nie zurück.
    lauf.cancel()
  }

  @Test
  fun `Abbruch des Aufrufers verwirft nichts und das Ergebnis kommt spaet`() = runBlocking {
    mitActivity()
    val lauf = async(start = CoroutineStart.UNDISPATCHED) { plugin.kassieren(auftrag) }
    lauf.cancelAndJoin()
    assertTrue(Vorgaenge.istOffen(Anfrage.KASSIEREN))
    assertTrue(plugin.onActivityResult(0x5303, Activity.RESULT_OK, ergebnis(1)))
    assertEquals(1L, plugin.spaetesErgebnis("K-1")?.androidCode)
  }

  @Test
  fun `Kassieren uebergibt Betrag 1250 als BigDecimal 12 50 und die fremdKennung`() = runBlocking {
    mitActivity()
    val lauf = async(start = CoroutineStart.UNDISPATCHED) { plugin.kassieren(auftrag) }
    assertEquals("K-1", sdk.letzterAuftrag?.fremdKennung)
    assertEquals(1250L, sdk.letzterAuftrag?.betragCent)
    assertEquals(BigDecimal("12.50"), betragAusCent(1250))
    plugin.onActivityResult(0x5303, Activity.RESULT_OK, ergebnis(1))
    lauf.await()
    Unit
  }

  @Test
  fun `ungueltige Zahlung gibt androidCode 4 und gibt den Vorgang frei`() = runBlocking {
    mitActivity()
    sdk.kassierenFehler = ZahlungUngueltig(IllegalArgumentException())
    assertEquals(4L, plugin.kassieren(auftrag).androidCode)
    assertFalse(Vorgaenge.istOffen(Anfrage.KASSIEREN))
  }

  @Test
  fun `Fehler beim Oeffnen gibt keinFenster und gibt den Vorgang frei`() = runBlocking {
    mitActivity()
    sdk.kassierenFehler = IllegalStateException()
    val roh = plugin.kassieren(auftrag)
    assertTrue(roh.ohneErgebnis)
    assertFalse(roh.keinFenster)
    assertFalse(Vorgaenge.istOffen(Anfrage.KASSIEREN))
  }

  @Test
  fun `ActivityNotFoundException gibt keinFenster`() = runBlocking {
    mitActivity()
    sdk.kassierenFehler = ActivityNotFoundException()
    assertTrue(plugin.kassieren(auftrag).keinFenster)
    assertFalse(Vorgaenge.istOffen(Anfrage.KASSIEREN))
  }

  @Test
  fun `Error aus kassierenOeffnen gibt den Eintrag frei`() = runBlocking {
    mitActivity()
    sdk.kassierenFehler = NoClassDefFoundError("x")
    assertTrue(plugin.kassieren(auftrag).ohneErgebnis)
    sdk.kassierenFehler = null
    val lauf = async(start = CoroutineStart.UNDISPATCHED) { plugin.kassieren(auftrag) }
    assertTrue(Vorgaenge.istOffen(Anfrage.KASSIEREN))
    plugin.onActivityResult(0x5303, Activity.RESULT_OK, ergebnis(1))
    assertFalse(lauf.await().laeuftSchon)
  }

  @Test
  fun `Ergebnis ohne offenen Eintrag landet im Spaeten-Speicher`() {
    val tx = TxFelder("TX1", 12.5, "EUR", "SUCCESSFUL", "MC1", "K-9", emptyMap())
    val roh = zahlungAuslesen(1, "TX1", tx)
    plugin.zahlungLiefern(roh)
    assertEquals("TX1", Vorgaenge.spaet("K-9")?.transaktionsCode)
    assertNull(Vorgaenge.spaet("K-9"))
  }
}
