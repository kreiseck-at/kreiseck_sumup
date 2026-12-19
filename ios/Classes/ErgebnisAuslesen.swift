import Foundation
import SumUpSDK

/// Das rohe Ergebnis des SumUp-SDK für Dart. Reine Funktionen auf Grundtypen:
/// hier wird nichts eingestuft, nur gelesen. Ob "nichts abgebucht" gilt, entscheidet
/// allein die Einstufung in Dart; darum nie einen Wert erfinden oder glätten.
enum ErgebnisAuslesen {
  /// Aus Ergebnis und Fehler des SDK. `erfolg` ist `nil`, wenn es kein
  /// Ergebnisobjekt gab; `ohneErgebnis` gilt nur, wenn das Fenster ohne jede
  /// Rückmeldung des SDK zuging (Wache).
  static func roh(
    erfolg: Bool?, transaktionsCode: String?, info: [String: Any]?, fehler: NSError?, haendler: String?,
    ohneErgebnis: Bool
  ) -> ZahlungRoh {
    let code = (transaktionsCode?.isEmpty ?? true) ? nil : transaktionsCode
    let status = (info?["status"] as? String).flatMap { $0.isEmpty ? nil : $0.uppercased() }
    let waehrung = (info?["currency"] as? String).flatMap { $0.isEmpty ? nil : $0 }
    let haendlerCode = (haendler?.isEmpty ?? true) ? nil : haendler
    return ZahlungRoh(
      erfolg: erfolg,
      transaktionsCode: code,
      betragCent: cent(info?["amount"]),
      waehrung: waehrung,
      haendler: haendlerCode,
      fremdKennung: nil,
      androidCode: nil,
      iosFehler: fehler.map { fehlerName($0) },
      iosFehlerCode: fehler.map { Int64($0.code) },
      iosStatus: status,
      ohneErgebnis: ohneErgebnis,
      keinFenster: false,
      laeuftSchon: false,
      transaktion: transaktion(code: code, info: info),
      ttpKarteGesehen: false)
  }

  /// Nur Text und Zahlen gehen hinaus, nie Verschachteltes.
  private static func transaktion(code: String?, info: [String: Any]?) -> [String?: Any?] {
    var aus: [String?: Any?] = [:]
    if let code { aus["transactionCode"] = code }
    guard let info else { return aus }
    let felder = [
      ("amount", "amount"), ("currency", "currency"), ("vatAmount", "vat_amount"), ("tipAmount", "tip_amount"),
      ("paymentType", "payment_type"), ("entryMode", "entry_mode"), ("installments", "installments"),
    ]
    for (aussen, innen) in felder {
      if let wert = einfach(info[innen]) { aus[aussen] = wert }
    }
    if let karte = info["card"] as? [String: Any] {
      if let wert = einfach(karte["type"]) { aus["cardType"] = wert }
      if let wert = einfach(karte["last_4_digits"]) { aus["cardLastDigits"] = wert }
    }
    return aus
  }

  private static func einfach(_ wert: Any?) -> Any? {
    switch wert {
    case let text as String: return text.isEmpty ? nil : text
    case let zahl as NSNumber: return zahl
    default: return nil
    }
  }

  /// Der Name des SDK-Fehlers für Dart: der Fall von `SumUpSDKError`, bei
  /// unbekanntem Code `code<N>`, bei fremder Herkunft `fremd`.
  static func fehlerName(_ fehler: NSError) -> String {
    guard fehler.domain == SumUpSDKErrorDomain else { return "fremd" }
    guard let art = SumUpSDKError(rawValue: fehler.code) else { return "code\(fehler.code)" }
    switch art {
    case .general: return "general"
    case .activationNeeded: return "activationNeeded"
    case .accountGeneral: return "accountGeneral"
    case .accountNotLoggedIn: return "accountNotLoggedIn"
    case .accountIsLoggedIn: return "accountIsLoggedIn"
    case .checkoutGeneral: return "checkoutGeneral"
    case .checkoutInProgress: return "checkoutInProgress"
    case .checkoutCurrencyCodeMismatch: return "checkoutCurrencyCodeMismatch"
    case .duplicateForeignID: return "duplicateForeignID"
    case .invalidAccessToken: return "invalidAccessToken"
    case .invalidAmountDecimals: return "invalidAmountDecimals"
    case .invalidProcessAs: return "invalidProcessAs"
    case .invalidNumberOfInstallments: return "invalidNumberOfInstallments"
    case .tapToPayNotAvailable: return "tapToPayNotAvailable"
    case .tapToPayActivationNeeded: return "tapToPayActivationNeeded"
    case .tapToPayInternalError: return "tapToPayInternalError"
    case .tapToPayMinHardwareNotMet: return "tapToPayMinHardwareNotMet"
    case .tapToPayiOSVersionTooOld: return "tapToPayiOSVersionTooOld"
    case .tapToPayRequirementsNotMet: return "tapToPayRequirementsNotMet"
    @unknown default: return "code\(fehler.code)"
    }
  }

  /// Ein Eurobetrag (Text oder Zahl) in ganzen Cent. Nur exakt darstellbare,
  /// nicht negative Beträge; alles andere (NaN, unendlich, Bruchteile eines
  /// Cents, Text ohne Zahl, Wahrheitswert) ist `nil` – nie ein gerundeter Wert.
  static func cent(_ wert: Any?) -> Int64? {
    let euro: NSDecimalNumber
    switch wert {
    case let text as String:
      euro = NSDecimalNumber(string: text, locale: Locale(identifier: "en_US_POSIX"))
    case let zahl as NSNumber:
      if CFGetTypeID(zahl) == CFBooleanGetTypeID() { return nil }
      if CFNumberIsFloatType(zahl) {
        // Die kürzeste Schreibweise des Double (12.5, nicht 12.4999...).
        guard zahl.doubleValue.isFinite else { return nil }
        euro = NSDecimalNumber(string: "\(zahl.doubleValue)", locale: Locale(identifier: "en_US_POSIX"))
      } else {
        euro = NSDecimalNumber(decimal: zahl.decimalValue)
      }
    default:
      return nil
    }
    guard euro != NSDecimalNumber.notANumber else { return nil }
    let cent = euro.multiplying(by: NSDecimalNumber(value: 100))
    let ganz = cent.rounding(
      accordingToBehavior: NSDecimalNumberHandler(
        roundingMode: .plain, scale: 0, raiseOnExactness: false, raiseOnOverflow: false,
        raiseOnUnderflow: false, raiseOnDivideByZero: false))
    guard ganz == cent, cent.compare(NSDecimalNumber.zero) != .orderedAscending else { return nil }
    guard cent.compare(NSDecimalNumber(value: Int64.max)) != .orderedDescending else { return nil }
    return cent.int64Value
  }
}
