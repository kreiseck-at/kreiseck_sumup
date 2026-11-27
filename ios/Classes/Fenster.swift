import UIKit

/// Wartezeiten des Fensterwesens; in Tests durch einen Takt ersetzbar.
protocol Takt {
  func nach(_ sekunden: TimeInterval, _ aktion: @escaping () -> Void)
}

struct HauptTakt: Takt {
  func nach(_ sekunden: TimeInterval, _ aktion: @escaping () -> Void) {
    DispatchQueue.main.asyncAfter(deadline: .now() + sekunden, execute: aktion)
  }
}

/// Alles rund um die SumUp-Fenster: den freien Bildschirm der App finden, ein
/// Fenster bewachen und danach die Tastatur wegräumen. Nichts hier beendet die App.
enum Fenster {
  static var takt: Takt = HauptTakt()
  static var bildschirm: () -> UIViewController? = aktiverBildschirm

  /// Setzt Takt und Bildschirmsuche auf die echten Werte (für Tests).
  static func zuruecksetzen() {
    takt = HauptTakt()
    bildschirm = aktiverBildschirm
  }

  /// Der Bildschirm der App in der aktiven Szene.
  private static func aktiverBildschirm() -> UIViewController? {
    let szenen = UIApplication.shared.connectedScenes.compactMap { $0 as? UIWindowScene }
    let szene = szenen.first { $0.activationState == .foregroundActive }
      ?? szenen.first { $0.activationState == .foregroundInactive }
    return (szene?.windows.first(where: { $0.isKeyWindow }) ?? szene?.windows.first)?.rootViewController
  }

  /// Der Bildschirm der App, sobald nichts über ihm liegt und nichts auf- oder
  /// zugeht – etwa das SumUp-Anmeldefenster direkt vor dem Zahlfenster: UIKit
  /// verwirft ein Fenster still, das während eines Übergangs erscheinen soll,
  /// und ein Fenster über einem anderen geht mit diesem zu. Nach 3 s (30 Versuche
  /// im Abstand von 0,1 s) `nil`. Vorher gibt die App den Fokus ab ([tastaturWeg]).
  static func wennFrei(versuch: Int = 0, _ weiter: @escaping (UIViewController?) -> Void) {
    if let oben = bildschirm(), oben.presentedViewController == nil, oben.transitionCoordinator == nil {
      tastaturWeg(oben)
      return weiter(oben)
    }
    guard versuch < 30 else { return weiter(nil) }
    takt.nach(0.1) { wennFrei(versuch: versuch + 1, weiter) }
  }

  /// Die Wache über einem SumUp-Fenster: ist es erschienen und danach `ruhe`
  /// Blicke (je 0,5 s) in Folge zu, und gilt `fertig`, antwortet `dann` – falls
  /// das SDK es bis dahin nicht getan hat (weggewischt, Fehler ohne Rückmeldung).
  /// Erscheint es nie, antwortet sie nach 10 s ebenso.
  static func bewachen<T>(
    _ oben: UIViewController, _ antwort: Antwort<T>, ruhe: Int, fertig: @escaping () -> Bool = { true },
    gesehen: Bool = false, zu: Int = 0, blick: Int = 0, _ dann: @escaping () -> Void
  ) {
    takt.nach(0.5) {
      let offen = oben.presentedViewController != nil
      let schonGesehen = gesehen || offen
      // Schon beantwortet: nur noch warten, bis das Fenster zu ist (höchstens
      // 600 Blicke, 5 min), dann die Tastatur wegräumen.
      if !antwort.offen {
        if !offen { return nachSumup(oben) }
        guard blick < 600 else { return }
        return bewachen(
          oben, antwort, ruhe: ruhe, fertig: fertig, gesehen: schonGesehen, zu: zu, blick: blick + 1, dann)
      }
      let zuJetzt = schonGesehen && !offen && fertig() ? zu + 1 : 0
      if zuJetzt >= ruhe || (!schonGesehen && blick + 1 >= 20 && fertig()) {
        nachSumup(oben)
        return dann()
      }
      bewachen(
        oben, antwort, ruhe: ruhe, fertig: fertig, gesehen: schonGesehen, zu: zuJetzt, blick: blick + 1, dann)
    }
  }

  /// Nach einem SumUp-Fenster: die Tastatur weg, auch wenn UIKit den Fokus erst
  /// am Ende des Übergangs zurückgibt – aber nie, während schon das nächste
  /// SumUp-Fenster offen ist (Anmeldung direkt vor dem Zahlfenster).
  static func nachSumup(_ oben: UIViewController) {
    tastaturWeg(oben)
    for spaeter in [0.4, 1.0] {
      takt.nach(spaeter) {
        if oben.presentedViewController == nil { tastaturWeg(oben) }
      }
    }
  }

  /// Keine Tastatur, die der App nicht gehört (Gerätetest 18.11.2026: nach der
  /// SumUp-Anmeldung blieb eine Tastatur stehen, die nicht mehr wegging, und eine
  /// Rückfrage lag unter ihr). Geht ein Fenster zu, gibt UIKit den Fokus an den
  /// zurück, der ihn vorher hatte – auch an ein verstecktes Eingabefeld von
  /// Flutter, von dem die App nichts weiß.
  static func tastaturWeg(_ oben: UIViewController) {
    oben.view.window?.endEditing(true)
    UIApplication.shared.sendAction(#selector(UIResponder.resignFirstResponder), to: nil, from: nil, for: nil)
  }
}
