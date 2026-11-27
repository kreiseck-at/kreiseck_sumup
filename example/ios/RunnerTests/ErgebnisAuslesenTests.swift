import SumUpSDK
import XCTest

@testable import kreiseck_sumup

class ErgebnisAuslesenTests: XCTestCase {
  func test_erfolgMitKarteLiestEndziffernUndTyp() {
    let info: [String: Any] = [
      "amount": "12.50", "currency": "EUR", "vat_amount": 2.08, "tip_amount": 0,
      "payment_type": "CARD", "entry_mode": "contactless", "installments": 1,
      "card": ["type": "VISA", "last_4_digits": "0000"],
    ]
    let roh = ErgebnisAuslesen.roh(
      erfolg: true, transaktionsCode: "TAAAAAAAAAA", info: info, fehler: nil, haendler: "MCODE0001",
      ohneErgebnis: false)
    XCTAssertEqual(roh.erfolg, true)
    XCTAssertEqual(roh.transaktionsCode, "TAAAAAAAAAA")
    XCTAssertEqual(roh.betragCent, 1250)
    XCTAssertEqual(roh.waehrung, "EUR")
    XCTAssertEqual(roh.haendler, "MCODE0001")
    XCTAssertEqual(roh.transaktion["cardType"] as? String, "VISA")
    XCTAssertEqual(roh.transaktion["cardLastDigits"] as? String, "0000")
    XCTAssertEqual(roh.transaktion["paymentType"] as? String, "CARD")
    XCTAssertEqual(roh.transaktion["entryMode"] as? String, "contactless")
    XCTAssertNotNil(roh.transaktion["vatAmount"])
    XCTAssertEqual(roh.transaktion["transactionCode"] as? String, "TAAAAAAAAAA")
    XCTAssertFalse(roh.ohneErgebnis)
    XCTAssertNil(roh.iosFehler)
  }

  func test_failedMitTransaktionsCodeGibtStatusFAILED() {
    let roh = ErgebnisAuslesen.roh(
      erfolg: false, transaktionsCode: "TBBBBBBBBBB", info: ["status": "failed"], fehler: nil, haendler: nil,
      ohneErgebnis: false)
    XCTAssertEqual(roh.erfolg, false)
    XCTAssertEqual(roh.iosStatus, "FAILED")
    XCTAssertEqual(roh.transaktionsCode, "TBBBBBBBBBB")
  }

  func test_leererTransaktionsCodeUndStatusWerdenNil() {
    let roh = ErgebnisAuslesen.roh(
      erfolg: false, transaktionsCode: "", info: ["status": ""], fehler: nil, haendler: "", ohneErgebnis: false)
    XCTAssertNil(roh.transaktionsCode)
    XCTAssertNil(roh.iosStatus)
    XCTAssertNil(roh.haendler)
  }

  func test_fehlerAusFremderDomainHeisstFremd() {
    let fehler = NSError(domain: NSPOSIXErrorDomain, code: 101)
    XCTAssertEqual(ErgebnisAuslesen.fehlerName(fehler), "fremd")
    let roh = ErgebnisAuslesen.roh(
      erfolg: nil, transaktionsCode: nil, info: nil, fehler: fehler, haendler: nil, ohneErgebnis: false)
    XCTAssertEqual(roh.iosFehler, "fremd")
    XCTAssertEqual(roh.iosFehlerCode, 101)
  }

  func test_unbekannterSumUpFehlerHeisstCodeN() {
    let fehler = NSError(domain: "com.sumup.sdk.error", code: 4711)
    // Die Domäne muss die des SDK sein, sonst gilt "fremd".
    XCTAssertEqual(ErgebnisAuslesen.fehlerName(fehler), "fremd")
    let echt = NSError(domain: SumUpSDKErrorDomain, code: 4711)
    XCTAssertEqual(ErgebnisAuslesen.fehlerName(echt), "code4711")
    let bekannt = NSError(domain: SumUpSDKErrorDomain, code: SumUpSDKError.accountNotLoggedIn.rawValue)
    XCTAssertEqual(ErgebnisAuslesen.fehlerName(bekannt), "accountNotLoggedIn")
  }

  func test_fehlerHatImmerNamenUndCode() {
    let echt = NSError(domain: SumUpSDKErrorDomain, code: 101)
    let roh = ErgebnisAuslesen.roh(
      erfolg: false, transaktionsCode: nil, info: nil, fehler: echt, haendler: nil, ohneErgebnis: false)
    XCTAssertNotNil(roh.iosFehler)
    XCTAssertEqual(roh.iosFehlerCode, 101)
    XCTAssertEqual(roh.erfolg, false)
  }

  func test_ohneErgebnisNurAufWunsch() {
    let roh = ErgebnisAuslesen.roh(
      erfolg: nil, transaktionsCode: nil, info: nil, fehler: nil, haendler: nil, ohneErgebnis: true)
    XCTAssertTrue(roh.ohneErgebnis)
    XCTAssertNil(roh.erfolg)
  }

  func test_centAusDezimal() {
    XCTAssertEqual(ErgebnisAuslesen.cent("12.50"), 1250)
    XCTAssertNil(ErgebnisAuslesen.cent(12.345))
    XCTAssertEqual(ErgebnisAuslesen.cent(NSNumber(value: 12.5)), 1250)
    XCTAssertEqual(ErgebnisAuslesen.cent(NSDecimalNumber(string: "0.01")), 1)
    XCTAssertNil(ErgebnisAuslesen.cent("-1.00"))
    XCTAssertNil(ErgebnisAuslesen.cent("abc"))
    XCTAssertNil(ErgebnisAuslesen.cent(Double.nan))
    XCTAssertNil(ErgebnisAuslesen.cent(Double.infinity))
    XCTAssertNil(ErgebnisAuslesen.cent(nil))
    XCTAssertNil(ErgebnisAuslesen.cent(true))
  }

  func test_verschachteltesLandetNichtInTransaktion() {
    let info: [String: Any] = ["amount": "1.00", "payment_type": ["a": 1], "entry_mode": [1, 2], "card": "text"]
    let roh = ErgebnisAuslesen.roh(
      erfolg: true, transaktionsCode: "TCCCCCCCCCC", info: info, fehler: nil, haendler: nil, ohneErgebnis: false)
    XCTAssertNil(roh.transaktion["paymentType"])
    XCTAssertNil(roh.transaktion["entryMode"])
    XCTAssertNil(roh.transaktion["cardType"])
    for (_, wert) in roh.transaktion {
      XCTAssertTrue(wert is String || wert is NSNumber)
    }
  }
}
