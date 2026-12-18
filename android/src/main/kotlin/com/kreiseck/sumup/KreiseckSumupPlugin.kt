package com.kreiseck.sumup

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.nfc.NfcAdapter
import android.os.Build
import io.flutter.embedding.engine.plugins.FlutterPlugin
import io.flutter.embedding.engine.plugins.activity.ActivityAware
import io.flutter.embedding.engine.plugins.activity.ActivityPluginBinding
import io.flutter.plugin.common.BinaryMessenger
import io.flutter.plugin.common.PluginRegistry
import java.util.concurrent.atomic.AtomicInteger
import kotlin.coroutines.resume
import kotlinx.coroutines.suspendCancellableCoroutine

/**
 * Pigeon-Host über dem SumUp-SDK. Rohwerte gehen unbewertet an Dart; der
 * Affiliate-Key lebt prozessweit, damit eine neue Engine ihn nicht verliert.
 */
class KreiseckSumupPlugin internal constructor(
  private val sdk: SdkTor,
  private val ttp: TapToPayErzeuger = { TapToPayFabrik.erzeugen(it) },
  private val ttpEingebaut: Boolean = TapToPayFabrik.eingebaut,
  private val halter: TokenHalter = TtpProzess.halter,
  private val haltFuer: (Context) -> ProzessHalt = { DienstHalt(it) },
) : FlutterPlugin, ActivityAware, PluginRegistry.ActivityResultListener, SumupNativ {

  constructor() : this(EchtesSdkTor())

  internal var kontext: Context? = null
  private var activity: Activity? = null
  private var bindung: ActivityPluginBinding? = null
  private var bote: BinaryMessenger? = null
  private var quelleGesetzt = false

  companion object {
    @Volatile
    private var schluessel: String? = null

    internal fun zuruecksetzen() {
      schluessel = null
    }
  }

  // --- Engine ---

  override fun onAttachedToEngine(binding: FlutterPlugin.FlutterPluginBinding) {
    kontext = binding.applicationContext
    bote = binding.binaryMessenger
    SumupNativ.setUp(binding.binaryMessenger, this)
  }

  override fun onDetachedFromEngine(binding: FlutterPlugin.FlutterPluginBinding) {
    SumupNativ.setUp(binding.binaryMessenger, null)
    Vorgaenge.verwaisen(this)
    // Der Token bleibt im Halter: eine laufende Zahlung braucht ihn weiter.
    TtpProzess.loeseQuelle(this)
    quelleGesetzt = false
    bote = null
    kontext = null
  }

  // --- Activity ---

  private fun binde(binding: ActivityPluginBinding) {
    bindung?.removeActivityResultListener(this)
    bindung = binding
    activity = binding.activity
    binding.addActivityResultListener(this)
  }

  private fun loese() {
    bindung?.removeActivityResultListener(this)
    bindung = null
    activity = null
  }

  override fun onAttachedToActivity(binding: ActivityPluginBinding) = binde(binding)
  override fun onReattachedToActivityForConfigChanges(binding: ActivityPluginBinding) = binde(binding)
  override fun onDetachedFromActivityForConfigChanges() = loese()
  override fun onDetachedFromActivity() {
    loese()
    // Die Activity ist endgültig weg; ein Ergebnis kommt nicht mehr. Offene
    // Fenster-Vorgänge dieses Plugins beenden, sonst bleibt der nächste gesperrt.
    // Kassieren bleibt offen: dort greift der Weg über späte Ergebnisse.
    Vorgaenge.beantworten(
      Anfrage.ANMELDEN,
      AnmeldungRoh(angemeldet = istAngemeldet(), androidCode = null, iosFehler = null, keinFenster = false),
      this,
    )
    Vorgaenge.beantworten(Anfrage.LESER, Unit, this)
  }

  override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?): Boolean {
    when (requestCode) {
      Anfrage.ANMELDEN -> {
        val extras = data?.extras
        val code = if (extras != null && extras.containsKey(RESULT_CODE_SCHLUESSEL)) {
          extras.getInt(RESULT_CODE_SCHLUESSEL)
        } else {
          null
        }
        val roh = if (code != null) {
          AnmeldungRoh(
            angemeldet = code == 1 || angemeldetSicher(),
            androidCode = code.toLong(),
            iosFehler = null,
            keinFenster = false,
          )
        } else {
          AnmeldungRoh(angemeldet = angemeldetSicher(), androidCode = null, iosFehler = null, keinFenster = false)
        }
        return Vorgaenge.beantworten(Anfrage.ANMELDEN, roh)
      }
      Anfrage.LESER -> return Vorgaenge.beantworten(Anfrage.LESER, Unit)
      Anfrage.KASSIEREN -> {
        zahlungLiefern(zahlungAusExtras(data?.extras))
        return true
      }
      else -> return false
    }
  }

  // --- Hilfen ---

  /** Ohne offenen Eintrag (z. B. Fenster in neuem Prozess wiederhergestellt) wird das Ergebnis gemerkt. */
  internal fun zahlungLiefern(roh: ZahlungRoh) {
    if (!Vorgaenge.beantworten(Anfrage.KASSIEREN, roh)) {
      roh.fremdKennung?.let { Vorgaenge.merkeSpaet(it, roh) }
    }
  }

  private fun gestartet(): Boolean = schluessel != null

  private fun angemeldetSicher(): Boolean =
    try {
      sdk.istAngemeldet()
    } catch (fehler: Exception) {
      false
    }

  private fun nichtGestartet() = FlutterError("nicht_gestartet", "starten wurde nicht aufgerufen", null)

  /** Öffnet ein Fenster und wartet auf sein Ergebnis; `null`, wenn der Vorgang nicht aufging. */
  private suspend fun fensterAbwarten(anfrage: Int, oeffnen: () -> Unit): Any? =
    suspendCancellableCoroutine { fortsetzung ->
      val angelegt = Vorgaenge.oeffnen(anfrage, null, this) { wert -> fortsetzung.resume(wert) }
      if (!angelegt) {
        fortsetzung.resume(null)
        return@suspendCancellableCoroutine
      }
      fortsetzung.invokeOnCancellation { Vorgaenge.beantworten(anfrage, null, this) }
      try {
        oeffnen()
      } catch (fehler: Throwable) {
        Vorgaenge.beantworten(anfrage, null, this)
      }
    }

  private suspend fun anmelden(token: String?): AnmeldungRoh {
    val key = schluessel ?: return AnmeldungRoh(angemeldet = false, androidCode = null, iosFehler = null, keinFenster = false)
    val fenster = activity
      ?: return AnmeldungRoh(angemeldet = false, androidCode = null, iosFehler = null, keinFenster = true)
    val antwort = fensterAbwarten(Anfrage.ANMELDEN) {
      sdk.anmeldenOeffnen(fenster, key, token, Anfrage.ANMELDEN)
    }
    return antwort as? AnmeldungRoh
      ?: AnmeldungRoh(angemeldet = angemeldetSicher(), androidCode = null, iosFehler = null, keinFenster = true)
  }

  // --- SumupNativ ---

  /**
   * Wie auf iOS: ein Key je Prozess. Derselbe Key noch einmal ist `true` ohne neuen
   * SDK-Start (eine neue Engine verliert so die Anmeldung nicht), ein anderer `false`.
   */
  override fun starten(affiliateKey: String): Boolean = synchronized(SdkStart) {
    // Prüfen und Setzen des Keys unter derselben Sperre wie der SDK-Start: zwei
    // Engines mit verschiedenen Keys können nicht beide durchkommen.
    if (affiliateKey.isEmpty()) return false
    schluessel?.let { return it == affiliateKey }
    val ctx = kontext ?: return false
    try {
      SdkStart.einmal(ctx, sdk)
      schluessel = affiliateKey
      true
    } catch (fehler: Throwable) {
      false
    }
  }

  override fun istGestartet(): Boolean = gestartet()

  override fun istAngemeldet(): Boolean = gestartet() && angemeldetSicher()

  override suspend fun mitTokenAnmelden(accessToken: String): AnmeldungRoh = anmelden(accessToken)

  override suspend fun mitFensterAnmelden(): AnmeldungRoh = anmelden(null)

  override fun haendler(): HaendlerDaten? {
    if (!gestartet()) return null
    return try {
      sdk.haendler()
    } catch (fehler: Exception) {
      null
    }
  }

  override suspend fun leserEinstellungen() {
    if (!gestartet()) throw nichtGestartet()
    val fenster = activity ?: return
    fensterAbwarten(Anfrage.LESER) { sdk.leserOeffnen(fenster, Anfrage.LESER) }
  }

  override fun leserVorbereiten() {
    if (!gestartet()) return
    try {
      sdk.vorbereiten()
    } catch (fehler: Exception) {
      // Vorbereiten ist nur eine Beschleunigung; ein Fehler ändert nichts.
    }
  }

  override suspend fun abmelden() {
    tapToPayBeenden()
    if (!gestartet()) return
    try {
      sdk.abmelden()
    } catch (fehler: Exception) {
      // Das Ergebnis liest die Dart-Schicht über istAngemeldet.
    }
  }

  override suspend fun vergessen() {
    abmelden()
    kontext?.let { SumupSpeicher.vergessen(it) }
  }

  override fun speicher(): SpeicherDaten {
    val ctx = kontext ?: return SpeicherDaten(lesbar = false, anmeldung = false, haendler = null, leser = null)
    return SumupSpeicher.stand(ctx)
  }

  /**
   * Prüft Gerät, NFC und Token-Quelle und startet das SDK einmal je Prozess. Die SDK-Klassen
   * werden erst ab Android 11 angefasst.
   */
  override suspend fun tapToPayStand(): TapToPayRoh {
    if (!ttpEingebaut) return TapToPayRoh(eingebaut = false)
    geraetGrund()?.let { return ttpGrund(it) }
    if (!quelleGesetzt || !halter.auffrischen()) return ttpGrund("keinToken")
    val tor = tor() ?: return ttpGrund("init")
    TtpStart.sicherstellen(tor, halter).onFailure { return ttpGrund("init", (it as? TtpFehler)?.code) }
    return TapToPayRoh(eingebaut = true, verfuegbar = true, aktiviert = true)
  }

  /** Auf Android gibt es keine eigene Aktivierung. */
  override suspend fun tapToPayAktivieren(): TapToPayRoh = tapToPayStand()

  /** `osZuAlt`, `keinNfc`, `nfcAus`, `init` (kein Context) oder `null`, wenn das Gerät passt. */
  private fun geraetGrund(): String? {
    if (Build.VERSION.SDK_INT < 30) return "osZuAlt"
    val ctx = kontext ?: return "init"
    val nfc = try {
      NfcAdapter.getDefaultAdapter(ctx)
    } catch (fehler: Exception) {
      null
    } ?: return "keinNfc"
    val nfcAn = try {
      nfc.isEnabled
    } catch (fehler: Exception) {
      false
    }
    return if (nfcAn) null else "nfcAus"
  }

  private fun ttpGrund(grund: String, code: Int? = null) =
    TapToPayRoh(eingebaut = true, androidGrund = grund, androidCode = code?.toLong())

  private fun tor(): TapToPayTor? {
    val ctx = kontext ?: return null
    return TtpStart.tor { ttp(ctx) }
  }

  private suspend fun tapToPayBeenden() {
    if (ttpEingebaut && TtpStart.istGestartet) tor()?.let { TtpStart.beenden(it) }
    halter.leeren()
  }

  override fun tapToPayProduktname(): String? = null

  /**
   * Öffnet die Zahlung und wartet auf ihr Ergebnis. Bricht der Aufrufer ab, bleibt der Vorgang
   * offen: das Ergebnis der Activity kommt trotzdem und wird dann als „spät“ gemerkt, nie verworfen.
   */
  override suspend fun kassieren(auftrag: ZahlAuftrag): ZahlungRoh {
    // Tap to Pay geht nie in den Leser-Weg, auch nicht ohne eingebautes SDK.
    if (auftrag.weg == ZahlWeg.TAP_TO_PAY) return tapToPayKassieren(auftrag)
    val fenster = activity ?: return leereZahlung(keinFenster = true)
    val key = schluessel ?: throw nichtGestartet()
    return suspendCancellableCoroutine { fortsetzung ->
      // 0 wartend, 1 geliefert, 2 Aufrufer abgebrochen
      val zustand = AtomicInteger(0)
      val angelegt = Vorgaenge.oeffnen(Anfrage.KASSIEREN, auftrag.fremdKennung, this) { wert ->
        val roh = wert as? ZahlungRoh ?: leereZahlung(ohneErgebnis = true)
        if (zustand.compareAndSet(0, 1)) {
          fortsetzung.resume(roh)
        } else {
          Vorgaenge.merkeSpaet(auftrag.fremdKennung, roh)
        }
      }
      if (!angelegt) {
        fortsetzung.resume(leereZahlung(laeuftSchon = true))
        return@suspendCancellableCoroutine
      }
      fortsetzung.invokeOnCancellation { zustand.compareAndSet(0, 2) }
      try {
        sdk.kassierenOeffnen(fenster, key, auftrag, Anfrage.KASSIEREN)
      } catch (fehler: ZahlungUngueltig) {
        // Ungültige Anfrage, nichts lief.
        Vorgaenge.beantworten(Anfrage.KASSIEREN, leereZahlung(androidCode = 4), this)
      } catch (fehler: ActivityNotFoundException) {
        // Es gibt kein Fenster, nichts lief.
        Vorgaenge.beantworten(Anfrage.KASSIEREN, leereZahlung(keinFenster = true), this)
      } catch (fehler: Throwable) {
        // Beim Start ist unklar, ob das SumUp-Fenster schon läuft: nie "nichts lief" behaupten.
        Vorgaenge.beantworten(Anfrage.KASSIEREN, leereZahlung(ohneErgebnis = true), this)
      }
    }
  }

  /**
   * Zahlung über Tap to Pay. Alles vor [Vorgaenge.oeffnen] heißt: es lief nichts. Danach läuft
   * die Zahlung prozessweit ([TtpZahlung]); bricht der Aufrufer ab, wird ihr Ergebnis als „spät“
   * gemerkt, nie verworfen.
   */
  private suspend fun tapToPayKassieren(auftrag: ZahlAuftrag): ZahlungRoh {
    if (!ttpEingebaut) return leereZahlung(ttpEreignis = "nichtEingebaut")
    val key = schluessel ?: throw nichtGestartet()
    when (geraetGrund()) {
      null -> {}
      "nfcAus" -> return leereZahlung(ttpEreignis = "nfcAus")
      "init" -> return leereZahlung(ttpEreignis = "nichtEingebaut")
      else -> return leereZahlung(ttpEreignis = "geraetUngeeignet")
    }
    if (!quelleGesetzt) return leereZahlung(ttpEreignis = "keinToken")
    val tor = tor() ?: return leereZahlung(ttpEreignis = "nichtEingebaut")
    return suspendCancellableCoroutine { fortsetzung ->
      // 0 wartend, 1 geliefert, 2 Aufrufer abgebrochen
      val zustand = AtomicInteger(0)
      val angelegt = Vorgaenge.oeffnen(Anfrage.KASSIEREN, auftrag.fremdKennung, this) { wert ->
        val roh = wert as? ZahlungRoh ?: ttpRoh("ohneEreignis", null, false)
        if (zustand.compareAndSet(0, 1)) {
          fortsetzung.resume(roh)
        } else {
          Vorgaenge.merkeSpaet(auftrag.fremdKennung, roh)
        }
      }
      if (!angelegt) {
        fortsetzung.resume(leereZahlung(laeuftSchon = true))
        return@suspendCancellableCoroutine
      }
      fortsetzung.invokeOnCancellation { zustand.compareAndSet(0, 2) }
      TtpZahlung.starten(
        tor,
        auftrag,
        key,
        halt = kontext?.let(haltFuer) ?: KeinHalt,
        vorher = {
          if (!halter.auffrischen()) {
            leereZahlung(ttpEreignis = "keinToken")
          } else {
            // startPayment lief nie: ein gescheiterter oder zu langer Start ist „nichts abgebucht“.
            TtpStart.sicherstellen(tor, halter).exceptionOrNull()?.let {
              ttpRoh("startFehler", null, false, code = (it as? TtpFehler)?.code)
            }
          }
        },
        nachtrag = { roh -> Vorgaenge.merkeSpaet(auftrag.fremdKennung, roh) },
      ) { roh ->
        Vorgaenge.beantworten(Anfrage.KASSIEREN, roh)
      }
    }
  }

  override fun spaetesErgebnis(fremdKennung: String): ZahlungRoh? = Vorgaenge.spaet(fremdKennung)

  /**
   * Dart meldet, ob eine Token-Quelle gesetzt ist. Jeder Wechsel leert den Token: eine neue Quelle
   * kann einen anderen Händler meinen.
   */
  override fun tapToPayQuelle(gesetzt: Boolean) {
    quelleGesetzt = gesetzt
    halter.leeren()
    if (gesetzt) {
      bote?.let { b ->
        val rueckruf = SumupRueckruf(b)
        TtpProzess.setzeQuelle(this) { rueckruf.tokenHolen() }
      }
    } else {
      TtpProzess.loeseQuelle(this)
    }
  }
}
