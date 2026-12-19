package com.kreiseck.sumup

import android.app.Activity
import android.content.Context
import android.content.pm.PackageManager
import android.nfc.NfcAdapter
import androidx.test.core.app.ApplicationProvider
import io.flutter.embedding.engine.plugins.activity.ActivityPluginBinding
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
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
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowNfcAdapter

@RunWith(RobolectricTestRunner::class)
class KassierenTapToPayTest {
  private val sdk = FalschesSdkTor()
  private val tor = FalschesTapToPayTor()
  private var erzeugt = 0
  private val context: Context get() = ApplicationProvider.getApplicationContext()
  private val auftrag = ZahlAuftrag(1250, "EUR", "K-1", ZahlWeg.TAP_TO_PAY)
  private val halter = TokenHalter(
    holen = { TokenRoh("tok-geheim", null) },
    aufHauptthread = { false },
    holOrt = Dispatchers.Unconfined,
  )
  private val ta1 = TtpAusgabe("TA1", "srv-1", "VISA", "4242", "MH-1", "visa")
  private val halt = FalscherHalt()

  @Before
  fun vorbereiten() {
    Vorgaenge.zuruecksetzen()
    KreiseckSumupPlugin.zuruecksetzen()
    SdkStart.zuruecksetzen()
    TtpStart.zuruecksetzen()
    TtpZahlung.zuruecksetzen()
    nfc(vorhanden = true, an = true)
  }

  @After
  fun aufraeumen() {
    Vorgaenge.zuruecksetzen()
    KreiseckSumupPlugin.zuruecksetzen()
    SdkStart.zuruecksetzen()
    TtpStart.zuruecksetzen()
    TtpZahlung.zuruecksetzen()
  }

  private fun nfc(vorhanden: Boolean, an: Boolean) {
    shadowOf(context.packageManager).setSystemFeature(PackageManager.FEATURE_NFC, vorhanden)
    ShadowNfcAdapter.setNfcHardwareExists(vorhanden)
    if (vorhanden) shadowOf(NfcAdapter.getDefaultAdapter(context)).setEnabled(an)
  }

  private fun plugin(eingebaut: Boolean, mitActivity: Boolean = true, quelle: Boolean = true): KreiseckSumupPlugin {
    val p = KreiseckSumupPlugin(sdk, { erzeugt++; tor }, eingebaut, halter) { halt }
    p.kontext = context
    p.starten("key")
    if (quelle) p.tapToPayQuelle(true)
    if (mitActivity) {
      val b = Mockito.mock(ActivityPluginBinding::class.java)
      Mockito.`when`(b.activity).thenReturn(Robolectric.buildActivity(Activity::class.java).get())
      p.onAttachedToActivity(b)
    }
    return p
  }

  private fun folge(vararg e: TtpEreignis): (Long, String, String) -> Flow<TtpEreignis> =
    { _, _, _ -> flow { for (x in e) emit(x) } }

  private fun kassiere(p: KreiseckSumupPlugin = plugin(eingebaut = true)) =
    runBlocking { withTimeout(5_000) { p.kassieren(auftrag) } }

  private suspend fun warteBis(bedingung: () -> Boolean) {
    withTimeout(5_000) { while (!bedingung()) delay(5) }
  }

  @Test
  fun `ohne eingebautes SDK nie eine Leserzahlung`() = runBlocking {
    val roh = plugin(eingebaut = false).kassieren(auftrag)
    assertEquals("nichtEingebaut", roh.ttpEreignis)
    assertFalse(roh.ttpKarteGesehen)
    assertFalse(roh.ohneErgebnis)
    assertFalse("Leser geöffnet", sdk.aufrufe.contains("kassierenOeffnen"))
    assertEquals(0, erzeugt)
  }

  @Test
  fun `ohne eingebautes SDK und ohne Activity trotzdem nichtEingebaut`() = runBlocking {
    val roh = plugin(eingebaut = false, mitActivity = false).kassieren(auftrag)
    assertEquals("nichtEingebaut", roh.ttpEreignis)
    assertFalse(roh.keinFenster)
    assertFalse(sdk.aufrufe.contains("kassierenOeffnen"))
  }

  @Test
  fun `Karte gesehen und fertig ist bezahlt ohne Leser`() {
    tor.zahlung = folge(TtpEreignis.KarteGesehen, TtpEreignis.Fertig(ta1))
    val roh = kassiere()
    assertEquals("fertig", roh.ttpEreignis)
    assertEquals(true, roh.erfolg)
    assertEquals("TA1", roh.transaktionsCode)
    assertEquals("MH-1", roh.haendler)
    assertTrue(roh.ttpKarteGesehen)
    assertNull(roh.betragCent)
    assertNull(roh.fremdKennung)
    assertEquals(mapOf("transactionCode" to "TA1", "cardType" to "VISA", "cardLastDigits" to "4242"), roh.transaktion)
    assertFalse(sdk.aufrufe.contains("kassierenOeffnen"))
    assertEquals(listOf("init", "zahlen"), tor.aufrufe)
  }

  @Test
  fun `Betrag, Kennung und Schluessel gehen an das SDK`() {
    var gesehen: Triple<Long, String, String>? = null
    tor.zahlung = { b, k, s -> gesehen = Triple(b, k, s); flow { emit(TtpEreignis.Fertig(ta1)) } }
    kassiere()
    assertEquals(Triple(1250L, "K-1", "key"), gesehen)
  }

  @Test
  fun `fertig und geschlossen ergibt genau eine Antwort`() {
    tor.zahlung = folge(TtpEreignis.Fertig(ta1), TtpEreignis.Geschlossen(ta1))
    val roh = kassiere()
    assertEquals("fertig", roh.ttpEreignis)
    assertNull(Vorgaenge.spaet("K-1"))
    assertFalse(Vorgaenge.istOffen(Anfrage.KASSIEREN))
  }

  @Test
  fun `TtpZahlung antwortet einmal und sammelt still weiter`() = runBlocking {
    val antworten = mutableListOf<ZahlungRoh>()
    val zuEnde = CompletableDeferred<Unit>()
    tor.zahlung = { _, _, _ ->
      flow {
        emit(TtpEreignis.Fertig(ta1))
        emit(TtpEreignis.Geschlossen(ta1))
        emit(TtpEreignis.Unbekannt(null))
        zuEnde.complete(Unit)
      }
    }
    TtpZahlung.starten(tor, auftrag, "key") { synchronized(antworten) { antworten += it } }
    withTimeout(5_000) { zuEnde.await() }
    delay(50)
    assertEquals(1, synchronized(antworten) { antworten.size })
    assertEquals("fertig", antworten[0].ttpEreignis)
  }

  @Test
  fun `Aufrufer bricht ab und das spaete Fertig wird gemerkt`() = runBlocking {
    val tor2 = CompletableDeferred<Unit>()
    tor.zahlung = { _, _, _ -> flow { tor2.await(); emit(TtpEreignis.Fertig(ta1)) } }
    val p = plugin(eingebaut = true)
    val lauf = async(start = CoroutineStart.UNDISPATCHED) { p.kassieren(auftrag) }
    warteBis { tor.aufrufe.contains("zahlen") }
    lauf.cancelAndJoin()
    assertTrue(Vorgaenge.istOffen(Anfrage.KASSIEREN))
    tor2.complete(Unit)
    var roh: ZahlungRoh? = null
    warteBis { p.spaetesErgebnis("K-1").also { roh = it } != null }
    assertEquals("fertig", roh?.ttpEreignis)
    assertEquals("TA1", roh?.transaktionsCode)
    assertNull(p.spaetesErgebnis("K-1"))
  }

  @Test
  fun `zweites kassieren waehrend eines laeuft`() = runBlocking {
    val weiter = CompletableDeferred<Unit>()
    tor.zahlung = { _, _, _ -> flow { weiter.await(); emit(TtpEreignis.Fertig(ta1)) } }
    val p = plugin(eingebaut = true)
    val erste = async(start = CoroutineStart.UNDISPATCHED) { p.kassieren(auftrag) }
    warteBis { tor.aufrufe.contains("zahlen") }
    val zweite = withTimeout(5_000) { p.kassieren(auftrag.copy(fremdKennung = "K-2")) }
    assertTrue(zweite.laeuftSchon)
    weiter.complete(Unit)
    assertEquals("fertig", withTimeout(5_000) { erste.await() }.ttpEreignis)
    assertEquals(1, tor.aufrufe.count { it == "zahlen" })
  }

  @Test
  fun `Ausnahme nach der Karte`() {
    tor.zahlung = { _, _, _ -> flow { emit(TtpEreignis.KarteGesehen); throw TtpFehler(201) } }
    val roh = kassiere()
    assertEquals("ausnahme", roh.ttpEreignis)
    assertEquals(201L, roh.ttpFehlerCode)
    assertTrue(roh.ttpKarteGesehen)
    assertNull(roh.erfolg)
  }

  @Test
  fun `fremde Ausnahme hat keinen Code`() {
    tor.zahlung = { _, _, _ -> flow { throw IllegalStateException("weg") } }
    val roh = kassiere()
    assertEquals("ausnahme", roh.ttpEreignis)
    assertNull(roh.ttpFehlerCode)
    assertFalse(roh.ttpKarteGesehen)
  }

  @Test
  fun `Ende ohne Endereignis`() {
    tor.zahlung = folge(TtpEreignis.KarteGesehen)
    val roh = kassiere()
    assertEquals("ohneEreignis", roh.ttpEreignis)
    assertTrue(roh.ttpKarteGesehen)
  }

  @Test
  fun `gescheitert und abgebrochen tragen Code und Ausgabe`() {
    tor.zahlung = folge(TtpEreignis.KarteGesehen, TtpEreignis.Gescheitert(ta1, 1025))
    val g = kassiere()
    assertEquals("gescheitert", g.ttpEreignis)
    assertEquals(1025L, g.ttpFehlerCode)
    assertNull(g.erfolg)
    assertEquals("TA1", g.transaktionsCode)
    tor.zahlung = folge(TtpEreignis.Abgebrochen(null))
    val a = kassiere(plugin(eingebaut = true))
    assertEquals("abgebrochen", a.ttpEreignis)
    assertFalse(a.ttpKarteGesehen)
    assertNull(a.transaktionsCode)
  }

  @Test
  fun `nach der Sicherheitspruefung wird das SDK nicht neu gestartet`() = runBlocking {
    // Beenden nach 301 macht das SDK unbrauchbar, auch über einen App-Neustart hinweg (Gerätetest 18.12.2026).
    for (zahlung in listOf(folge(TtpEreignis.Gescheitert(null, 301)), { _, _, _ -> flow { throw TtpFehler(305) } })) {
      tor.zahlung = zahlung
      halt.leeren()
      kassiere()
      warteBis { halt.stand() == listOf("an", "aus") }
    }
    tor.zahlung = folge(TtpEreignis.Fertig(ta1))
    assertEquals("fertig", kassiere().ttpEreignis)
    assertEquals(listOf("init", "zahlen", "zahlen", "zahlen"), tor.aufrufe)
  }

  @Test
  fun `unbrauchbares SDK wird vor der naechsten Zahlung einmal neu gestartet`() = runBlocking {
    for (code in listOf(0, 108, 606)) {
      TtpStart.zuruecksetzen()
      TtpStart.pause = 1
      tor.aufrufe.clear()
      tor.nachBeendenNochGestartet = 1
      tor.zahlung = folge(TtpEreignis.Gescheitert(null, code))
      halt.leeren()
      val erste = kassiere()
      assertEquals("gescheitert", erste.ttpEreignis)
      assertEquals(code.toLong(), erste.ttpFehlerCode)
      warteBis { halt.stand() == listOf("an", "aus") }
      // Der Hinweis des SDK bleibt stehen: beendet wird erst vor der nächsten Zahlung.
      assertEquals(listOf("init", "zahlen"), tor.aufrufe)

      // Das SDK meldet kurz nach dem Beenden noch 107; gezahlt wird erst nach einem frischen Start.
      tor.zahlung = folge(TtpEreignis.Fertig(ta1))
      assertEquals("fertig", kassiere().ttpEreignis)
      assertEquals("fertig", kassiere().ttpEreignis)
      assertEquals(listOf("init", "zahlen", "beenden", "init", "init", "zahlen", "zahlen"), tor.aufrufe)
      // Die Antwort kommt vor dem Ende der Zahlung: erst danach darf die nächste Runde den Halt leeren.
      warteBis { TtpZahlung.keineLaeuft() }
    }
  }

  @Test
  fun `Ausnahme 108 startet das SDK vor der naechsten Zahlung ebenso neu`() = runBlocking {
    tor.zahlung = { _, _, _ -> flow { throw TtpFehler(108) } }
    assertEquals("ausnahme", kassiere().ttpEreignis)
    warteBis { halt.stand() == listOf("an", "aus") }
    tor.zahlung = folge(TtpEreignis.Fertig(ta1))
    assertEquals("fertig", kassiere().ttpEreignis)
    assertEquals(listOf("init", "zahlen", "beenden", "init", "zahlen"), tor.aufrufe)
  }

  @Test
  fun `Vergessen erledigt den vorgemerkten Neustart`() = runBlocking {
    tor.zahlung = folge(TtpEreignis.Gescheitert(null, 0))
    val p = plugin(eingebaut = true)
    assertEquals("gescheitert", withTimeout(5_000) { p.kassieren(auftrag) }.ttpEreignis)
    warteBis { halt.stand() == listOf("an", "aus") }
    p.vergessen()
    tor.zahlung = folge(TtpEreignis.Fertig(ta1))
    assertEquals("fertig", withTimeout(5_000) { p.kassieren(auftrag.copy(fremdKennung = "K-2")) }.ttpEreignis)
    assertEquals("fertig", withTimeout(5_000) { p.kassieren(auftrag.copy(fremdKennung = "K-3")) }.ttpEreignis)
    assertEquals(listOf("init", "zahlen", "beenden", "init", "zahlen", "zahlen"), tor.aufrufe)
  }

  @Test
  fun `andere Ausgaenge lassen das SDK gestartet`() = runBlocking {
    for (zahlung in listOf(
      folge(TtpEreignis.KarteGesehen, TtpEreignis.Gescheitert(null, 0)),
      folge(TtpEreignis.Gescheitert(ta1, 1025)),
      folge(TtpEreignis.Gescheitert(null, 1024)),
      folge(TtpEreignis.Gescheitert(null, null)),
      folge(TtpEreignis.Abgebrochen(null)),
      folge(TtpEreignis.Fertig(ta1)),
    )) {
      tor.zahlung = zahlung
      halt.leeren()
      kassiere()
      warteBis { halt.stand() == listOf("an", "aus") }
    }
    tor.zahlung = folge(TtpEreignis.Fertig(ta1))
    kassiere()
    assertFalse(tor.aufrufe.contains("beenden"))
    assertTrue(TtpStart.istGestartet)
  }

  @Test
  fun `waehrend eine andere Zahlung laeuft wird das SDK nicht neu gestartet`() = runBlocking {
    TtpZahlung.wache = 200
    val erste = CompletableDeferred<Unit>()
    var n = 0
    tor.zahlung = { _, _, _ ->
      when (n++) {
        0 -> flow { erste.await(); emit(TtpEreignis.Fertig(ta1)) }
        1 -> folge(TtpEreignis.Gescheitert(null, 0))(0, "", "")
        else -> folge(TtpEreignis.Fertig(ta1))(0, "", "")
      }
    }
    val p = plugin(eingebaut = true)
    assertEquals("zeitAbgelaufen", withTimeout(5_000) { p.kassieren(auftrag) }.ttpEreignis)
    assertEquals("gescheitert", withTimeout(5_000) { p.kassieren(auftrag.copy(fremdKennung = "K-2")) }.ttpEreignis)
    assertEquals("fertig", withTimeout(5_000) { p.kassieren(auftrag.copy(fremdKennung = "K-3")) }.ttpEreignis)
    assertFalse(tor.aufrufe.contains("beenden"))
    erste.complete(Unit)
    warteBis { halt.stand() == listOf("an", "aus") }
    assertEquals("fertig", withTimeout(5_000) { p.kassieren(auftrag.copy(fremdKennung = "K-4")) }.ttpEreignis)
    assertEquals(listOf("init", "zahlen", "zahlen", "zahlen", "beenden", "init", "zahlen"), tor.aufrufe)
  }

  @Test
  fun `Erfolg nach einem unklaren Ende wird als spaetes Ergebnis gemerkt`() = runBlocking {
    tor.zahlung = folge(TtpEreignis.Unbekannt(null), TtpEreignis.Geschlossen(ta1))
    val p = plugin(eingebaut = true)
    assertEquals("unbekannt", kassiere(p).ttpEreignis)
    var spaet: ZahlungRoh? = null
    warteBis { p.spaetesErgebnis("K-1").also { spaet = it } != null }
    assertEquals("geschlossen", spaet?.ttpEreignis)
    assertEquals(true, spaet?.erfolg)
    assertEquals("TA1", spaet?.transaktionsCode)
  }

  @Test
  fun `Erfolg nach Ablehnung oder Abbruch wird nur als unklar gemerkt`() = runBlocking {
    for (erstes in listOf(TtpEreignis.Gescheitert(ta1, 1025), TtpEreignis.Abgebrochen(null))) {
      tor.zahlung = folge(erstes, TtpEreignis.Geschlossen(ta1))
      val p = plugin(eingebaut = true)
      assertNull(kassiere(p).erfolg)
      var spaet: ZahlungRoh? = null
      warteBis { p.spaetesErgebnis("K-1").also { spaet = it } != null }
      // Widerspruch des SDK: nie „bezahlt“, aber der Transaktionscode geht nicht verloren.
      assertNull(spaet?.erfolg)
      assertEquals("TA1", spaet?.transaktionsCode)
    }
  }

  @Test
  fun `Abbruch mit Kartenziffern gilt als Karte gesehen`() {
    tor.zahlung = folge(TtpEreignis.Abgebrochen(ta1))
    assertTrue(kassiere().ttpKarteGesehen)
    tor.zahlung = folge(TtpEreignis.Abgebrochen(ta1.copy(endziffern = "")))
    assertFalse(kassiere().ttpKarteGesehen)
  }

  @Test
  fun `falscher Haendler vor der Karte meldet das SDK vor der naechsten Zahlung neu an`() = runBlocking {
    tor.zahlung = folge(TtpEreignis.Gescheitert(null, 202))
    val erste = kassiere()
    assertEquals(202L, erste.ttpFehlerCode)
    warteBis { halt.stand() == listOf("an", "aus") }
    assertEquals(listOf("init", "zahlen"), tor.aufrufe)
    tor.zahlung = folge(TtpEreignis.Fertig(ta1))
    assertEquals("fertig", kassiere().ttpEreignis)
    assertEquals(listOf("init", "zahlen", "beenden", "init", "zahlen"), tor.aufrufe)
  }

  @Test
  fun `eine Zahlung, die nie endet, sperrt den Neustart nicht fuer immer`() = runBlocking {
    TtpZahlung.wache = 100
    // Lang genug, dass die zweite Zahlung auch auf einem langsamen Rechner vorher beginnt.
    TtpZahlung.nachfrist = 1_500
    val weiter = CompletableDeferred<Unit>()
    var n = 0
    tor.zahlung = { _, _, _ ->
      when (n++) {
        0 -> flow { weiter.await(); emit(TtpEreignis.Fertig(ta1)) }
        1 -> folge(TtpEreignis.Gescheitert(null, 0))(0, "", "")
        else -> folge(TtpEreignis.Fertig(ta1))(0, "", "")
      }
    }
    val p = plugin(eingebaut = true)
    assertEquals("zeitAbgelaufen", withTimeout(5_000) { p.kassieren(auftrag) }.ttpEreignis)
    assertEquals(listOf("an"), halt.stand())
    assertEquals("gescheitert", withTimeout(5_000) { p.kassieren(auftrag.copy(fremdKennung = "K-2")) }.ttpEreignis)
    warteBis { halt.stand() == listOf("an", "aus") }
    assertEquals("fertig", withTimeout(5_000) { p.kassieren(auftrag.copy(fremdKennung = "K-3")) }.ttpEreignis)
    assertEquals(listOf("init", "zahlen", "zahlen", "beenden", "init", "zahlen"), tor.aufrufe)
    warteBis { halt.stand() == listOf("an", "aus", "an", "aus") }
    // Das Ergebnis der hängenden Zahlung kommt trotzdem noch an und zählt nicht doppelt als beendet.
    weiter.complete(Unit)
    warteBis { p.spaetesErgebnis("K-1") != null }
    delay(50)
    assertTrue(TtpZahlung.keineLaeuft())
    assertEquals(listOf("an", "aus", "an", "aus"), halt.stand())
  }

  @Test
  fun `vor jeder Zahlung wird ein uebrig gebliebenes Fenster des SDK geschlossen`() = runBlocking {
    tor.zahlung = folge(TtpEreignis.Gescheitert(null, 1023))
    kassiere()
    warteBis { halt.stand() == listOf("an", "aus") }
    tor.zahlung = folge(TtpEreignis.Fertig(ta1))
    assertEquals("fertig", kassiere().ttpEreignis)
    assertEquals(listOf(0, 1), tor.fensterZu)
  }

  @Test
  fun `das Fenster einer laufenden Zahlung bleibt offen`() = runBlocking {
    TtpZahlung.wache = 100
    val erste = CompletableDeferred<Unit>()
    var n = 0
    tor.zahlung = { _, _, _ ->
      if (n++ == 0) flow { erste.await(); emit(TtpEreignis.Fertig(ta1)) } else folge(TtpEreignis.Fertig(ta1))(0, "", "")
    }
    val p = plugin(eingebaut = true)
    assertEquals("zeitAbgelaufen", withTimeout(5_000) { p.kassieren(auftrag) }.ttpEreignis)
    assertEquals("fertig", withTimeout(5_000) { p.kassieren(auftrag.copy(fremdKennung = "K-2")) }.ttpEreignis)
    erste.complete(Unit)
    assertEquals(listOf(0), tor.fensterZu)
  }

  @Test
  fun `laesst sich das alte Fenster nicht schliessen, wird trotzdem gezahlt`() {
    tor.fensterFehler = IllegalStateException("weg")
    tor.zahlung = folge(TtpEreignis.Fertig(ta1))
    assertEquals("fertig", kassiere().ttpEreignis)
  }

  @Test
  fun `Abmelden waehrend einer Zahlung beendet das SDK erst danach`() = runBlocking {
    val weiter = CompletableDeferred<Unit>()
    tor.zahlung = { _, _, _ -> flow { weiter.await(); emit(TtpEreignis.Fertig(ta1)) } }
    val p = plugin(eingebaut = true)
    val lauf = async(start = CoroutineStart.UNDISPATCHED) { p.kassieren(auftrag) }
    warteBis { tor.aufrufe.contains("zahlen") }
    withTimeout(5_000) { p.abmelden() }
    assertFalse(tor.aufrufe.contains("beenden"))
    weiter.complete(Unit)
    assertEquals("fertig", withTimeout(5_000) { lauf.await() }.ttpEreignis)
    warteBis { halt.stand() == listOf("an", "aus") }
    assertEquals("fertig", withTimeout(5_000) { p.kassieren(auftrag.copy(fremdKennung = "K-2")) }.ttpEreignis)
    assertEquals(listOf("init", "zahlen", "beenden", "init", "zahlen"), tor.aufrufe)
  }

  @Test
  fun `Start scheitert mit 302`() {
    tor.initFehler = TtpFehler(302)
    val roh = kassiere()
    assertEquals("startFehler", roh.ttpEreignis)
    assertEquals(302L, roh.ttpFehlerCode)
    assertFalse(roh.ttpKarteGesehen)
    assertFalse(tor.aufrufe.contains("zahlen"))
    assertFalse(Vorgaenge.istOffen(Anfrage.KASSIEREN))
  }

  @Test
  fun `haengender Start endet nach der Frist ohne Zahlung`() {
    TtpStart.frist = 200
    tor.initHaengt = true
    val beginn = System.nanoTime()
    val roh = kassiere()
    val ms = (System.nanoTime() - beginn) / 1_000_000
    assertEquals("startFehler", roh.ttpEreignis)
    assertNull(roh.ttpFehlerCode)
    assertFalse(roh.ttpKarteGesehen)
    assertTrue("zu früh: $ms ms", ms >= 200)
    assertFalse(tor.aufrufe.contains("zahlen"))
    assertFalse(Vorgaenge.istOffen(Anfrage.KASSIEREN))
  }

  @Test
  fun `Zahlung ohne Endereignis endet nach der Wache und das spaete Ergebnis wird gemerkt`() = runBlocking {
    TtpZahlung.wache = 200
    val weiter = CompletableDeferred<Unit>()
    tor.zahlung = { _, _, _ -> flow { emit(TtpEreignis.KarteGesehen); weiter.await(); emit(TtpEreignis.Fertig(ta1)) } }
    val p = plugin(eingebaut = true)
    val roh = withTimeout(5_000) { p.kassieren(auftrag) }
    assertEquals("zeitAbgelaufen", roh.ttpEreignis)
    assertTrue(roh.ttpKarteGesehen)
    assertNull(roh.erfolg)
    assertFalse("Kasse bleibt gesperrt", Vorgaenge.istOffen(Anfrage.KASSIEREN))
    weiter.complete(Unit)
    var spaet: ZahlungRoh? = null
    warteBis { p.spaetesErgebnis("K-1").also { spaet = it } != null }
    assertEquals("fertig", spaet?.ttpEreignis)
    assertEquals("TA1", spaet?.transaktionsCode)
  }

  @Test
  fun `Endereignis vor der Wache wird nicht nachgetragen`() = runBlocking {
    TtpZahlung.wache = 200
    tor.zahlung = folge(TtpEreignis.Fertig(ta1))
    assertEquals("fertig", kassiere().ttpEreignis)
    delay(400)
    assertNull(plugin(eingebaut = true).spaetesErgebnis("K-1"))
  }

  @Test
  fun `Prozesshalt laeuft vom Zahlungsbeginn bis zum Ende des Flows`() = runBlocking {
    val weiter = CompletableDeferred<Unit>()
    tor.zahlung = { _, _, _ -> flow { emit(TtpEreignis.KarteGesehen); weiter.await(); emit(TtpEreignis.Fertig(ta1)) } }
    val p = plugin(eingebaut = true)
    val lauf = async(start = CoroutineStart.UNDISPATCHED) { p.kassieren(auftrag) }
    warteBis { tor.aufrufe.contains("zahlen") }
    assertEquals(listOf("an"), halt.stand())
    weiter.complete(Unit)
    assertEquals("fertig", withTimeout(5_000) { lauf.await() }.ttpEreignis)
    warteBis { halt.stand() == listOf("an", "aus") }
  }

  @Test
  fun `Prozesshalt bleibt nach der Wache, bis die Zahlung wirklich endet`() = runBlocking {
    TtpZahlung.wache = 200
    val weiter = CompletableDeferred<Unit>()
    tor.zahlung = { _, _, _ -> flow { emit(TtpEreignis.KarteGesehen); weiter.await(); emit(TtpEreignis.Fertig(ta1)) } }
    val p = plugin(eingebaut = true)
    assertEquals("zeitAbgelaufen", withTimeout(5_000) { p.kassieren(auftrag) }.ttpEreignis)
    assertEquals(listOf("an"), halt.stand())
    weiter.complete(Unit)
    warteBis { halt.stand() == listOf("an", "aus") }
  }

  @Test
  fun `Aufrufer bricht ab und der Prozesshalt bleibt bis zum Ende der Zahlung`() = runBlocking {
    val weiter = CompletableDeferred<Unit>()
    tor.zahlung = { _, _, _ -> flow { weiter.await(); emit(TtpEreignis.Fertig(ta1)) } }
    val p = plugin(eingebaut = true)
    val lauf = async(start = CoroutineStart.UNDISPATCHED) { p.kassieren(auftrag) }
    warteBis { tor.aufrufe.contains("zahlen") }
    lauf.cancelAndJoin()
    assertEquals(listOf("an"), halt.stand())
    weiter.complete(Unit)
    warteBis { halt.stand() == listOf("an", "aus") }
  }

  @Test
  fun `Prozesshalt endet auch nach einer Ausnahme des SDK`() = runBlocking {
    tor.zahlung = { _, _, _ -> flow { emit(TtpEreignis.KarteGesehen); throw TtpFehler(201) } }
    assertEquals("ausnahme", kassiere().ttpEreignis)
    warteBis { halt.stand() == listOf("an", "aus") }
  }

  @Test
  fun `ohne Zahlung kein Prozesshalt`() {
    tor.initFehler = TtpFehler(302)
    assertEquals("startFehler", kassiere().ttpEreignis)
    val ohneToken = KreiseckSumupPlugin(
      sdk,
      { tor },
      true,
      TokenHalter(holen = { null }, aufHauptthread = { false }, holOrt = Dispatchers.Unconfined),
    ) { halt }
    ohneToken.kontext = context
    ohneToken.starten("key")
    ohneToken.tapToPayQuelle(true)
    assertEquals("keinToken", kassiere(ohneToken).ttpEreignis)
    assertEquals(emptyList<String>(), halt.stand())
  }

  @Test
  fun `zwei Zahlungen zugleich halten den Prozess bis zur letzten`() = runBlocking {
    TtpZahlung.wache = 200
    val erste = CompletableDeferred<Unit>()
    val zweite = CompletableDeferred<Unit>()
    var n = 0
    tor.zahlung = { _, _, _ ->
      val warte = if (n++ == 0) erste else zweite
      flow { warte.await(); emit(TtpEreignis.Fertig(ta1)) }
    }
    val p = plugin(eingebaut = true)
    assertEquals("zeitAbgelaufen", withTimeout(5_000) { p.kassieren(auftrag) }.ttpEreignis)
    assertEquals("zeitAbgelaufen", withTimeout(5_000) { p.kassieren(auftrag.copy(fremdKennung = "K-2")) }.ttpEreignis)
    assertEquals(listOf("an"), halt.stand())
    erste.complete(Unit)
    warteBis { p.spaetesErgebnis("K-1") != null }
    delay(100)
    assertEquals(listOf("an"), halt.stand())
    zweite.complete(Unit)
    warteBis { halt.stand() == listOf("an", "aus") }
  }

  @Test
  @Config(sdk = [26])
  fun `Android 8 ist ungeeignet und erzeugt kein Tor`() {
    val roh = kassiere()
    assertEquals("geraetUngeeignet", roh.ttpEreignis)
    assertEquals(0, erzeugt)
    assertFalse(sdk.aufrufe.contains("kassierenOeffnen"))
  }

  @Test
  fun `NFC aus und ohne Quelle`() {
    nfc(vorhanden = true, an = false)
    assertEquals("nfcAus", kassiere().ttpEreignis)
    nfc(vorhanden = true, an = true)
    assertEquals("keinToken", kassiere(plugin(eingebaut = true, quelle = false)).ttpEreignis)
    assertTrue(tor.aufrufe.isEmpty())
    assertFalse(Vorgaenge.istOffen(Anfrage.KASSIEREN))
  }

  @Test
  fun `kein Feld traegt den Token`() {
    tor.zahlung = folge(TtpEreignis.KarteGesehen, TtpEreignis.Fertig(ta1))
    val roh = kassiere()
    assertEquals("tok-geheim", tor.tokenBeimInit)
    assertFalse(roh.toString().contains("tok-geheim"))
    for (wert in roh.toList()) assertFalse(wert.toString().contains("tok-geheim"))
  }
}
