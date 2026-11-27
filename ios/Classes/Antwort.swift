import Foundation

/// Eine Antwort an Dart: genau einmal und auf dem Hauptthread. Jede weitere
/// Antwort (etwa von der Wache nach der Rückmeldung des SDK) verpufft.
final class Antwort<T> {
  private var fertig: ((Result<T, Error>) -> Void)?

  init(_ fertig: @escaping (Result<T, Error>) -> Void) { self.fertig = fertig }

  /// Noch nicht geantwortet.
  var offen: Bool { fertig != nil }

  func senden(_ wert: T) { auf(.success(wert)) }

  func scheitern(_ fehler: Error) { auf(.failure(fehler)) }

  private func auf(_ ergebnis: Result<T, Error>) {
    if Thread.isMainThread { jetzt(ergebnis) } else { DispatchQueue.main.async { self.jetzt(ergebnis) } }
  }

  private func jetzt(_ ergebnis: Result<T, Error>) {
    guard let fertig else { return }
    self.fertig = nil
    fertig(ergebnis)
  }
}
