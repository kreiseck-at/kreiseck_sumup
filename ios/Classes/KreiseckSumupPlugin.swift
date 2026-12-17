import Flutter
import SumUpSDK
import UIKit

/// SumUp auf iOS: das SumUp-SDK direkt. Nichts hier beendet die App (kein
/// `as!`, kein erzwungenes Auspacken, kein `fatalError`), und jede Antwort an
/// Dart geht genau einmal hinaus – auch wenn ein SumUp-Fenster ohne Rückmeldung
/// zugeht.
public class KreiseckSumupPlugin: NSObject, FlutterPlugin, SumupNativ {
  public static func register(with registrar: FlutterPluginRegistrar) {
    let instanz = KreiseckSumupPlugin()
    SumupNativSetup.setUp(binaryMessenger: registrar.messenger(), api: instanz)
  }

  /// Der Key des erfolgreichen Starts. Das SDK startet nur einmal je App-Lauf,
  /// darum für den ganzen Prozess, nicht je Plugin-Instanz.
  private static var gestartetMit: String?

  private var gestartet: Bool { Self.gestartetMit != nil }

  // MARK: Start und Stand

  func starten(affiliateKey: String) throws -> Bool {
    guard !affiliateKey.isEmpty else { return false }
    if Self.gestartetMit == affiliateKey { return true }
    // Ein zweiter Start meldet das SDK immer als gescheitert; ein neuer Key
    // gilt erst nach einem Neustart der App.
    if gestartet { return false }
    let ok = SumUpSDK.setup(withAPIKey: affiliateKey)
    if ok { Self.gestartetMit = affiliateKey }
    return ok
  }

  func istGestartet() throws -> Bool { gestartet }

  func istAngemeldet() throws -> Bool { gestartet && SumUpSDK.isLoggedIn }

  func haendler() throws -> HaendlerDaten? {
    guard gestartet, let haendler = SumUpSDK.currentMerchant else { return nil }
    guard let code = haendler.merchantCode, !code.isEmpty else { return nil }
    return HaendlerDaten(code: code, waehrung: haendler.currencyCode ?? "")
  }

  func leserVorbereiten() throws {
    if gestartet && SumUpSDK.isLoggedIn { SumUpSDK.prepareForCheckout() }
  }

  /// iOS verrät seinen Speicher nicht.
  func speicher() throws -> SpeicherDaten { SpeicherDaten(lesbar: false, anmeldung: false) }

  /// iOS beendet den Prozess mit der App: es gibt kein Ergebnis nachzuliefern.
  func spaetesErgebnis(fremdKennung: String) throws -> ZahlungRoh? { nil }

  /// Nur Android-Tap-to-Pay braucht eine Token-Quelle; iOS meldet sich per Token oder Fenster an.
  func tapToPayQuelle(gesetzt: Bool) throws {}

  // MARK: Anmelden

  func mitTokenAnmelden(accessToken: String) async throws -> AnmeldungRoh {
    try await auf { (antwort: Antwort<AnmeldungRoh>) in
      guard self.gestartet else { return antwort.senden(AnmeldungRoh(angemeldet: false, keinFenster: false)) }
      // Das Token geht nur an das SDK, nie in ein Log.
      SumUpSDK.login(withToken: accessToken) { erfolg, fehler in
        if erfolg { return antwort.senden(AnmeldungRoh(angemeldet: true, keinFenster: false)) }
        antwort.senden(
          AnmeldungRoh(
            angemeldet: SumUpSDK.isLoggedIn, iosFehler: fehler.map { ErgebnisAuslesen.fehlerName($0 as NSError) },
            keinFenster: false))
      }
    }
  }

  func mitFensterAnmelden() async throws -> AnmeldungRoh {
    try await auf { (antwort: Antwort<AnmeldungRoh>) in
      guard self.gestartet else { return antwort.senden(AnmeldungRoh(angemeldet: false, keinFenster: false)) }
      if SumUpSDK.isLoggedIn { return antwort.senden(AnmeldungRoh(angemeldet: true, keinFenster: false)) }
      Fenster.wennFrei { oben in
        guard let oben else { return antwort.senden(AnmeldungRoh(angemeldet: false, keinFenster: true)) }
        SumUpSDK.presentLogin(from: oben, animated: true) { erfolg, fehler in
          // Angemeldet, oder ohne Fehler geschlossen (abgebrochen; oder schon
          // angemeldet). Ein Fehlversuch (etwa ein falsches Passwort) lässt das
          // Fenster offen: dann antwortet der nächste Versuch oder die Wache.
          if erfolg || fehler == nil {
            antwort.senden(AnmeldungRoh(angemeldet: erfolg || SumUpSDK.isLoggedIn, keinFenster: false))
          }
        }
        Fenster.bewachen(oben, antwort, ruhe: 2) {
          antwort.senden(AnmeldungRoh(angemeldet: SumUpSDK.isLoggedIn, keinFenster: false))
        }
      }
    }
  }

  // MARK: Leser

  func leserEinstellungen() async throws {
    try await auf { (antwort: Antwort<Void>) in
      guard self.gestartet else { return antwort.senden(()) }
      Fenster.wennFrei { oben in
        guard let oben else { return antwort.senden(()) }
        SumUpSDK.presentCardReaderSettings(from: oben, animated: true) { _, _ in antwort.senden(()) }
        Fenster.bewachen(oben, antwort, ruhe: 2) { antwort.senden(()) }
      }
    }
  }

  // MARK: Abmelden

  func abmelden() async throws {
    try await auf { (antwort: Antwort<Void>) in
      guard self.gestartet else { return antwort.senden(()) }
      SumUpSDK.logout { _, _ in antwort.senden(()) }
    }
  }

  /// Entkoppeln: eine Anmeldung oder ein gemerktes Passwort darf nicht beim
  /// nächsten Betrieb landen. Ohne Start in diesem App-Lauf geht nichts an das SDK.
  func vergessen() async throws {
    try await abmelden()
  }

  // MARK: Tap to Pay

  /// Der Stand von Tap to Pay. Das Entitlement
  /// `com.apple.developer.proximity-reader.payment.acceptance` gehört der App;
  /// fehlt es, meldet das SDK einen Fehler, und der Stand bleibt ohne Absturz offen.
  func tapToPayStand() async throws -> TapToPayRoh {
    try await auf { (antwort: Antwort<TapToPayRoh>) in
      guard self.gestartet, SumUpSDK.isLoggedIn else {
        return antwort.senden(TapToPayRoh(eingebaut: true, iosFehler: "accountNotLoggedIn"))
      }
      Self.tapToPayPruefen { antwort.senden($0) }
    }
  }

  func tapToPayAktivieren() async throws -> TapToPayRoh {
    try await auf { (antwort: Antwort<TapToPayRoh>) in
      guard self.gestartet, SumUpSDK.isLoggedIn else {
        return antwort.senden(TapToPayRoh(eingebaut: true, iosFehler: "accountNotLoggedIn"))
      }
      Fenster.wennFrei { oben in
        // Kein freier Bildschirm: nichts wurde gezeigt, der Stand bleibt offen.
        guard let oben else { return antwort.senden(TapToPayRoh(eingebaut: true)) }
        SumUpSDK.presentTapToPayActivation(from: oben, animated: true) { _, _ in
          Self.tapToPayPruefen { antwort.senden($0) }
        }
        Fenster.bewachen(oben, antwort, ruhe: 2) {
          Self.tapToPayPruefen { antwort.senden($0) }
        }
      }
    }
  }

  func tapToPayProduktname() throws -> String? {
    guard gestartet else { return nil }
    return SumUpSDK.tapToPayProductName()
  }

  /// Eine Antwort ohne SDK-Ergebnis.
  private static func leer(iosFehler: String? = nil, keinFenster: Bool = false, laeuftSchon: Bool = false)
    -> ZahlungRoh
  {
    ZahlungRoh(
      iosFehler: iosFehler, ohneErgebnis: false, keinFenster: keinFenster, laeuftSchon: laeuftSchon,
      transaktion: [:], ttpKarteGesehen: false)
  }

  private static func tapToPayPruefen(_ fertig: @escaping (TapToPayRoh) -> Void) {
    SumUpSDK.checkTapToPayAvailability { verfuegbar, aktiviert, fehler in
      let nsFehler = fehler as NSError?
      fertig(
        TapToPayRoh(
          // Bei einem Fehler sind die Wahrheitswerte des SDK keine Aussage:
          // sie bleiben offen, Name und Code erklären den Stand.
          eingebaut: true, verfuegbar: nsFehler == nil ? verfuegbar : nil,
          aktiviert: nsFehler == nil ? aktiviert : nil,
          iosFehler: nsFehler.map { ErgebnisAuslesen.fehlerName($0) },
          iosFehlerCode: nsFehler.map { Int64($0.code) }))
    }
  }

  // MARK: Kassieren

  func kassieren(auftrag: ZahlAuftrag) async throws -> ZahlungRoh {
    try await auf { (antwort: Antwort<ZahlungRoh>) in
      // Dart wirft vor dem Aufruf; nichts lief, Dart stuft es als nicht angemeldet ein.
      guard self.gestartet else { return antwort.senden(Self.leer(iosFehler: "accountNotLoggedIn")) }
      // Ein Betrag bis 0 erreicht das SDK nie (Dart prüft vorher). Unbekannter
      // Name: Dart stuft "unklar" ein; unerreichbar, darum bewusst ohne eigenen Fall.
      guard auftrag.betragCent > 0 else {
        return antwort.senden(Self.leer(iosFehler: "auftragUngueltig"))
      }
      if SumUpSDK.checkoutInProgress {
        return antwort.senden(Self.leer(laeuftSchon: true))
      }
      let anfrage = CheckoutRequest(
        total: NSDecimalNumber(mantissa: UInt64(auftrag.betragCent), exponent: -2, isNegative: false),
        title: auftrag.titel, currencyCode: auftrag.waehrung,
        paymentMethod: auftrag.weg == .tapToPay ? .tapToPay : .cardReader)
      anfrage.foreignTransactionID = auftrag.fremdKennung
      anfrage.skipScreenOptions = .success
      Fenster.wennFrei { oben in
        guard let oben else {
          return antwort.senden(Self.leer(keinFenster: true))
        }
        SumUpSDK.checkout(with: anfrage, from: oben) { ergebnis, fehler in
          antwort.senden(
            ErgebnisAuslesen.roh(
              erfolg: ergebnis?.success, transaktionsCode: ergebnis?.transactionCode,
              info: ergebnis?.additionalInfo as? [String: Any], fehler: fehler as NSError?,
              haendler: SumUpSDK.currentMerchant?.merchantCode, ohneErgebnis: false))
        }
        // Geht das Zahlfenster ohne Rückmeldung zu und läuft keine Zahlung mehr,
        // ist der Ausgang offen: Dart stuft "unklar" ein. Ein spätes Ergebnis hat
        // 10 s Vorrang.
        Fenster.bewachen(oben, antwort, ruhe: 20, fertig: { !SumUpSDK.checkoutInProgress }) {
          antwort.senden(
            ErgebnisAuslesen.roh(
              erfolg: nil, transaktionsCode: nil, info: nil, fehler: nil,
              haendler: SumUpSDK.currentMerchant?.merchantCode, ohneErgebnis: true))
        }
      }
    }
  }

  /// Führt `tun` auf dem Hauptthread aus und wartet auf die eine Antwort.
  private func auf<T>(_ tun: @escaping (Antwort<T>) -> Void) async throws -> T {
    try await withCheckedThrowingContinuation { fortsetzung in
      DispatchQueue.main.async {
        tun(Antwort<T> { fortsetzung.resume(with: $0) })
      }
    }
  }
}
