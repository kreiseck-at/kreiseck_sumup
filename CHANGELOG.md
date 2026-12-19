## 1.1.0

- Tap to Pay auf Android (SumUp-Tap-to-Pay-SDK 1.1.7), nur mit dem Bau-Schalter `kreiseckSumupTapToPay`; ohne ihn
  kommen weder SDK noch Berechtigung noch Dienst in die App. `ZahlWeg.tapToPay` auf Android öffnet dann keine
  Leserzahlung mehr (so in 1.0.1), sondern endet mit `SumupAbgebrochen` (`einrichtung`). Stand, Kassieren, späte
  Ergebnisse nach Engine-Ende, Sicherheitsprüfung des SDK.
- `tapToPayTokenQuelle`, `SumupToken`, `SumupTokenQuelle`: der Zugriffstoken des Händlers, nur im Speicher.
- Neu `TapToPayStand.nfcAus` und `TapToPayStand.sicherheitspruefung`, `SumupGrund.nfcAus` und
  `SumupGrund.sicherheitspruefung`. Ein erschöpfender `switch` über diese Enums braucht die neuen Zweige.
- `SumupUnklar` trägt `transaktionsCode` und `haendler`, sofern das SDK sie kennt.
- Android-Tap-to-Pay: Wird das SDK unbrauchbar („Couldn't start Tap to Pay“, Code 0), startet das Paket es vor der
  nächsten Zahlung neu. Ebenso, wenn es noch für einen anderen Händler angemeldet ist (Code 202).
- Android-Tap-to-Pay: Ein Zahlfenster, das der Händler über den Startbildschirm verlassen hat, schließt das Paket vor
  der nächsten Zahlung. Sonst zeigte Android nur das alte Fenster, und die neue Zahlung bekäme kein Ende.
- Eigene Attrappen mit `implements KreiseckSumup` brauchen `tapToPayTokenQuelle`.
- Beispiel-App: Feld für den Zugriffstoken.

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
