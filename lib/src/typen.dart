import 'nativ.g.dart' show ZahlWeg;

/// Auf welchem System die Zahlung lief.
enum SumupPlattform { android, ios }

/// Warum sicher nichts abgebucht wurde (nur bei [SumupAbgebrochen]).
enum SumupGrund {
  nichtGestartet,
  nichtAngemeldet,
  keyUngueltig,
  standortFehlt,
  keineVerbindung,
  keineBerechtigung,
  auftragUngueltig,
  nachkommastellen,
  osZuAlt,
  leserAus,
  schonAngemeldet,
  einrichtung,
  tapToPayAktivierung,
  geraetUngeeignet,
  keinFenster,
  laeuftSchon,
  vorDerKarte,
  abgelehnt,
  nfcAus,

  /// Android-Tap-to-Pay: Entwickleroptionen, USB-Debugging oder debugbarer Bau.
  /// Nach dem Ausschalten die App schließen und neu öffnen.
  sicherheitspruefung,
}

/// Ausgang einer Kartenzahlung. Im Zweifel [SumupUnklar], nie "nichts abgebucht".
sealed class SumupAusgang {
  const SumupAusgang();

  /// Roher Code des SDK (Android: Ergebniscode, iOS: Fehlercode), falls vorhanden.
  int? get code;
}

/// Bezahlt: Transaktionscode da; Kennung, Betrag und Währung passen, soweit das SDK sie meldet.
/// Tap to Pay auf Android meldet keines davon: [betragCent], [waehrung] und [fremdKennung] sind dort `null`.
final class SumupBezahlt extends SumupAusgang {
  const SumupBezahlt({
    required this.transaktionsCode,
    this.betragCent,
    this.waehrung,
    this.haendler,
    this.fremdKennung,
    this.transaktion = const <String, Object>{},
    this.code,
  });

  final String transaktionsCode;
  final int? betragCent;
  final String? waehrung;
  final String? haendler;
  final String? fremdKennung;

  /// Nur Text und Zahlen aus den zehn bekannten Schlüsseln.
  final Map<String, Object> transaktion;
  @override
  final int? code;
}

/// Das SDK meldet sicher: nicht durchgeführt (Karte abgelehnt).
final class SumupAbgelehnt extends SumupAusgang {
  const SumupAbgelehnt({this.code, this.iosStatus});
  @override
  final int? code;
  final String? iosStatus;
}

/// Sicher nichts abgebucht, weil die Zahlung nie bis zur Karte kam.
final class SumupAbgebrochen extends SumupAusgang {
  const SumupAbgebrochen({required this.grund, this.code});
  final SumupGrund grund;
  @override
  final int? code;
}

/// Ob bezahlt wurde, ist nicht sicher. Die App muss nachfragen.
final class SumupUnklar extends SumupAusgang {
  const SumupUnklar({
    this.code,
    this.iosFehler,
    this.betragAbweichend = false,
    this.transaktionsCode,
    this.haendler,
  });
  @override
  final int? code;
  final String? iosFehler;

  /// Transaktionscode, falls das SDK einen meldete (zum Nachfragen bei SumUp).
  final String? transaktionsCode;
  final String? haendler;

  /// Erfolg gemeldet, aber Betrag oder Währung weichen vom Auftrag ab.
  final bool betragAbweichend;
}

/// Eine Kartenzahlung, die gestartet werden soll.
class SumupAuftrag {
  const SumupAuftrag({
    required this.betragCent,
    required this.fremdKennung,
    this.waehrung = 'EUR',
    this.titel,
    this.weg = ZahlWeg.leser,
  });

  final int betragCent;
  final String fremdKennung;
  /// Tap to Pay auf Android nimmt keine Währung an und kassiert in der Währung des Händlerkontos.
  final String waehrung;
  final String? titel;
  final ZahlWeg weg;
}

/// Zugriffstoken für Tap to Pay auf Android. Lebt nur im Speicher; [toString] zeigt ihn nie.
class SumupToken {
  const SumupToken({required this.accessToken, this.gueltigBis});

  final String accessToken;

  /// Ablauf des Tokens; ohne Angabe gilt er fünf Minuten ab Abholung.
  final DateTime? gueltigBis;

  @override
  String toString() => 'SumupToken(gueltigBis: $gueltigBis)';
}

/// Liefert einen frischen Token oder `null`. Wird oft gerufen, auch mitten in einer Zahlung.
typedef SumupTokenQuelle = Future<SumupToken?> Function();
