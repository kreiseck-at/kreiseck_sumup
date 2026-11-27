package com.kreiseck.sumup

import android.app.Activity
import android.content.Context
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import io.flutter.embedding.engine.plugins.activity.ActivityPluginBinding
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mockito
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner

class FalschesSdkTor : SdkTor {
  var angemeldet = false
  val aufrufe = mutableListOf<String>()
  var letzterAuftrag: ZahlAuftrag? = null
  var kassierenFehler: Throwable? = null
  var anmeldenFehler: Throwable? = null
  var initFehler: Throwable? = null

  override fun init(context: Context) {
    aufrufe += "init"
    initFehler?.let { throw it }
  }
  override fun istAngemeldet(): Boolean { aufrufe += "istAngemeldet"; return angemeldet }
  override fun anmeldenOeffnen(activity: Activity, key: String, token: String?, anfrage: Int) {
    aufrufe += "anmeldenOeffnen"
    anmeldenFehler?.let { throw it }
  }
  override fun haendler(): HaendlerDaten? { aufrufe += "haendler"; return null }
  override fun leserOeffnen(activity: Activity, anfrage: Int) { aufrufe += "leserOeffnen" }
  override fun vorbereiten() { aufrufe += "vorbereiten" }
  override fun abmelden() { aufrufe += "abmelden" }
  override fun kassierenOeffnen(activity: Activity, key: String, auftrag: ZahlAuftrag, anfrage: Int) {
    aufrufe += "kassierenOeffnen"
    letzterAuftrag = auftrag
    kassierenFehler?.let { throw it }
  }
}

@RunWith(RobolectricTestRunner::class)
class KreiseckSumupPluginTest {
  private val sdk = FalschesSdkTor()
  private val plugin = KreiseckSumupPlugin(sdk)
  private val context: Context get() = ApplicationProvider.getApplicationContext()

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

  private fun binding(activity: Activity): ActivityPluginBinding {
    val b = Mockito.mock(ActivityPluginBinding::class.java)
    Mockito.`when`(b.activity).thenReturn(activity)
    return b
  }

  private fun ergebnis(code: Int?): Intent =
    Intent().also { if (code != null) it.putExtra(RESULT_CODE_SCHLUESSEL, code) }

  @Test
  fun `mitFensterAnmelden ohne Activity gibt keinFenster true und oeffnet nichts`() = runBlocking {
    plugin.starten("key")
    val roh = plugin.mitFensterAnmelden()
    assertTrue(roh.keinFenster)
    assertFalse(roh.angemeldet)
    assertFalse(sdk.aufrufe.contains("anmeldenOeffnen"))
  }

  @Test
  fun `Activity-Result Anmelden mit RESULT_CODE 1 gibt angemeldet true`() = runBlocking {
    plugin.starten("key")
    plugin.onAttachedToActivity(binding(Robolectric.buildActivity(Activity::class.java).get()))
    val warte = async(start = CoroutineStart.UNDISPATCHED) { plugin.mitFensterAnmelden() }
    assertTrue(sdk.aufrufe.contains("anmeldenOeffnen"))
    assertTrue(plugin.onActivityResult(0x5301, Activity.RESULT_OK, ergebnis(1)))
    val roh = warte.await()
    assertTrue(roh.angemeldet)
    assertEquals(1L, roh.androidCode)
    assertFalse(roh.keinFenster)
  }

  @Test
  fun `Activity-Result ohne Extras fragt istAngemeldet`() = runBlocking {
    plugin.starten("key")
    sdk.angemeldet = true
    plugin.onAttachedToActivity(binding(Robolectric.buildActivity(Activity::class.java).get()))
    val warte = async(start = CoroutineStart.UNDISPATCHED) { plugin.mitFensterAnmelden() }
    sdk.aufrufe.clear()
    plugin.onActivityResult(0x5301, Activity.RESULT_CANCELED, null)
    val roh = warte.await()
    assertTrue(roh.angemeldet)
    assertNull(roh.androidCode)
    assertTrue(sdk.aufrufe.contains("istAngemeldet"))
  }

  @Test
  fun `nach onReattachedToActivityForConfigChanges kommt das Ergebnis an`() = runBlocking {
    plugin.starten("key")
    plugin.onAttachedToActivity(binding(Robolectric.buildActivity(Activity::class.java).get()))
    val warte = async(start = CoroutineStart.UNDISPATCHED) { plugin.mitFensterAnmelden() }
    plugin.onDetachedFromActivityForConfigChanges()
    val neueBindung = binding(Robolectric.buildActivity(Activity::class.java).get())
    plugin.onReattachedToActivityForConfigChanges(neueBindung)
    Mockito.verify(neueBindung).addActivityResultListener(plugin)
    assertTrue(plugin.onActivityResult(0x5301, Activity.RESULT_OK, ergebnis(1)))
    assertTrue(warte.await().angemeldet)
  }

  @Test
  fun `vor starten ruft istAngemeldet das SDK nicht`() {
    assertFalse(plugin.istAngemeldet())
    assertNull(plugin.haendler())
    assertFalse(plugin.istGestartet())
    assertTrue(sdk.aufrufe.isEmpty())
  }

  @Test
  fun `tapToPayStand gibt eingebaut false`() = runBlocking {
    assertFalse(plugin.tapToPayStand().eingebaut)
    assertFalse(plugin.tapToPayAktivieren().eingebaut)
    assertNull(plugin.tapToPayProduktname())
  }

  @Test
  fun `Leser ohne Activity ist sofort fertig und ohne Extras nach dem Fenster auch`() = runBlocking {
    plugin.starten("key")
    plugin.leserEinstellungen()
    assertFalse(sdk.aufrufe.contains("leserOeffnen"))
    plugin.onAttachedToActivity(binding(Robolectric.buildActivity(Activity::class.java).get()))
    val warte = async(start = CoroutineStart.UNDISPATCHED) { plugin.leserEinstellungen() }
    assertTrue(sdk.aufrufe.contains("leserOeffnen"))
    plugin.onActivityResult(0x5302, Activity.RESULT_OK, null)
    warte.await()
    Unit
  }

  @Test
  fun `vergessen leert den Speicher und meldet ab, wenn gestartet`() = runBlocking {
    val prefs = context.getSharedPreferences("kaching_user_preferences", Context.MODE_PRIVATE)
    prefs.edit().putString("user.lastMid", "M1").commit()
    plugin.starten("key")
    plugin.vergessen()
    assertTrue(sdk.aufrufe.contains("abmelden"))
    assertFalse(plugin.speicher().anmeldung)
  }

  @Test
  fun `voller Detach beantwortet offenes Anmelden`() = runBlocking {
    plugin.starten("key")
    plugin.onAttachedToActivity(binding(Robolectric.buildActivity(Activity::class.java).get()))
    val warte = async(start = CoroutineStart.UNDISPATCHED) { plugin.mitFensterAnmelden() }
    plugin.onDetachedFromActivity()
    val roh = warte.await()
    assertFalse(roh.keinFenster)
    assertFalse(roh.angemeldet)
    assertNull(roh.androidCode)
  }

  @Test
  fun `nach vollem Detach oeffnet ein neues mitFensterAnmelden wieder ein Fenster`() = runBlocking {
    plugin.starten("key")
    plugin.onAttachedToActivity(binding(Robolectric.buildActivity(Activity::class.java).get()))
    val erste = async(start = CoroutineStart.UNDISPATCHED) { plugin.mitFensterAnmelden() }
    plugin.onDetachedFromActivity()
    erste.await()
    plugin.onAttachedToActivity(binding(Robolectric.buildActivity(Activity::class.java).get()))
    sdk.aufrufe.clear()
    val zweite = async(start = CoroutineStart.UNDISPATCHED) { plugin.mitFensterAnmelden() }
    assertTrue(sdk.aufrufe.contains("anmeldenOeffnen"))
    plugin.onActivityResult(0x5301, Activity.RESULT_OK, ergebnis(1))
    assertTrue(zweite.await().angemeldet)
  }

  @Test
  fun `Error aus anmeldenOeffnen gibt den Eintrag frei`() = runBlocking {
    plugin.starten("key")
    plugin.onAttachedToActivity(binding(Robolectric.buildActivity(Activity::class.java).get()))
    sdk.anmeldenFehler = NoClassDefFoundError("x")
    plugin.mitFensterAnmelden()
    assertFalse(Vorgaenge.istOffen(0x5301))
    sdk.anmeldenFehler = null
    sdk.aufrufe.clear()
    val zweite = async(start = CoroutineStart.UNDISPATCHED) { plugin.mitFensterAnmelden() }
    assertTrue(sdk.aufrufe.contains("anmeldenOeffnen"))
    plugin.onActivityResult(0x5301, Activity.RESULT_OK, ergebnis(1))
    assertTrue(zweite.await().angemeldet)
  }

  @Test
  fun `Abbruch der Coroutine raeumt den Vorgang auf`() = runBlocking {
    plugin.starten("key")
    plugin.onAttachedToActivity(binding(Robolectric.buildActivity(Activity::class.java).get()))
    val warte = async(start = CoroutineStart.UNDISPATCHED) { plugin.mitFensterAnmelden() }
    warte.cancel()
    assertFalse(Vorgaenge.istOffen(0x5301))
  }
}
