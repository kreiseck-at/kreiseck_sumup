import UIKit
import XCTest

@testable import kreiseck_sumup

/// Ein Takt, der jede Wartezeit sofort abläuft und sich die Zeiten merkt.
private final class SofortTakt: Takt {
  var zeiten: [TimeInterval] = []
  func nach(_ sekunden: TimeInterval, _ aktion: @escaping () -> Void) {
    zeiten.append(sekunden)
    aktion()
  }
}

class FensterTests: XCTestCase {
  private var takt = SofortTakt()

  override func setUp() {
    super.setUp()
    takt = SofortTakt()
    Fenster.takt = takt
    Fenster.bildschirm = { nil }
  }

  override func tearDown() {
    Fenster.zuruecksetzen()
    super.tearDown()
  }

  func test_wennFreiOhneSzeneLiefertNilNachDreiSekunden() {
    let fertig = expectation(description: "weiter")
    var ergebnis: UIViewController? = UIViewController()
    Fenster.wennFrei { oben in
      ergebnis = oben
      fertig.fulfill()
    }
    wait(for: [fertig], timeout: 2)
    XCTAssertNil(ergebnis)
    XCTAssertEqual(takt.zeiten.count, 30)
    XCTAssertEqual(takt.zeiten.reduce(0, +), 3.0, accuracy: 0.0001)
  }

  func test_wennFreiMitFreiemBildschirmAntwortetSofort() {
    let bildschirm = UIViewController()
    Fenster.bildschirm = { bildschirm }
    var ergebnis: UIViewController?
    Fenster.wennFrei { ergebnis = $0 }
    XCTAssertTrue(ergebnis === bildschirm)
    XCTAssertTrue(takt.zeiten.isEmpty)
  }

  func test_wacheAntwortetNachZehnSekundenOhneErscheinen() {
    let antwort = Antwort<Bool> { _ in }
    var gerufen = 0
    Fenster.bewachen(UIViewController(), antwort, ruhe: 2) { gerufen += 1 }
    XCTAssertEqual(gerufen, 1)
    XCTAssertEqual(takt.zeiten.filter { $0 == 0.5 }.count, 20)
  }

  func test_wacheLaesstEineBeantworteteAntwortInRuhe() {
    let antwort = Antwort<Bool> { _ in }
    antwort.senden(true)
    var gerufen = 0
    Fenster.bewachen(UIViewController(), antwort, ruhe: 2) { gerufen += 1 }
    XCTAssertEqual(gerufen, 0)
  }
}
