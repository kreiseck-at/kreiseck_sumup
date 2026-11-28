## 1.0.1

- Android: `play-services-location` wird mitgeliefert. Das SumUp-SDK braucht den Standortdienst; ohne ihn stürzte
  das Anmeldefenster ab, sobald die App die Standortfreigabe hatte.

## 1.0.0

- Sichere Dart-Schicht `KreiseckSumup` über den SumUp-SDKs (Android 6.0.0, iOS 6.2.1).
- Vier Ausgänge einer Zahlung (bezahlt, abgelehnt, abgebrochen, unklar); jeder Zweifel ist unklar.
- Anmelden mit Fenster oder Token, Händler, Leser einrichten, Speicher der Anmeldung, Vergessen.
- Späte Ergebnisse nach Prozess- oder Engine-Ende über `spaetesErgebnis`.
- Tap to Pay on iPhone: Stand, Aktivierung, Kassieren. Android-Tap-to-Pay folgt.
- Beispiel-App als Gerätetest-Werkzeug.
