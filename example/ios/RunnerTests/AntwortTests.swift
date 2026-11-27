import XCTest

@testable import kreiseck_sumup

class AntwortTests: XCTestCase {
  func test_sendetNurEinmal() {
    var empfangen: [Int] = []
    let antwort = Antwort<Int> { ergebnis in
      if case .success(let wert) = ergebnis { empfangen.append(wert) }
    }
    XCTAssertTrue(antwort.offen)
    antwort.senden(1)
    antwort.senden(2)
    XCTAssertFalse(antwort.offen)
    XCTAssertEqual(empfangen, [1])
  }

  func test_sendetAufDemHauptthread() {
    let fertig = expectation(description: "Antwort")
    var aufHauptthread = false
    let antwort = Antwort<Bool> { _ in
      aufHauptthread = Thread.isMainThread
      fertig.fulfill()
    }
    DispatchQueue.global().async { antwort.senden(true) }
    wait(for: [fertig], timeout: 2)
    XCTAssertTrue(aufHauptthread)
  }
}
