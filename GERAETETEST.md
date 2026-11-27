# Gerätetest

Je Zeile Gerät, Fassung und Datum eintragen. Werkzeug: die Beispiel-App in `example/`.

## Android-Leser (Air / Solo Lite)

Gerät: Galaxy A54 (SM-A546B), Android 17, Leser Solo Lite (UL924)  Fassung: 1.0.0 (d987563, Debug-Bau)  Datum: 27.11.2026

- [x] Starten: gestartet
- [x] Anmelden mit Fenster: angemeldet (Code 1)
- [ ] Anmelden mit Token (Sandbox) – braucht den Server (Plan 3)
- [x] Händler: Händlernummer und EUR
- [x] Leser einrichten: Solo Lite gekoppelt, Speicher meldet den Lesernamen
- [x] 1 EUR bezahlt (Code 1, 100 Cent, Transaktionscode)
- [x] Abbruch im SumUp-Fenster: abgelehnt, Code 2 (Android trennt Abbruch und Ablehnung nicht; beides sicher nichts abgebucht)
- [ ] Ablehnung (braucht ablehnende Karte)
- [x] Prozess während der Zahlung beendet (`run-as … kill -9` im Hintergrund), App zurückgeholt: Android stellt das
      SumUp-Fenster im neuen Prozess wieder her, kein Absturz (SDK-Start beim Prozessbeginn); das Fenster schließt sich
      ohne Zahlungsdaten, „Spätes Ergebnis“: nichts gemerkt. Die laufende Zahlung stirbt mit dem Prozess.
- [x] „Don't keep activities“ (über die Einstellungen, per adb gesetzt wirkt es nicht sofort): Android verwirft die
      App-Seite während der Zahlung, „Spätes Ergebnis“ nach dem Neuaufbau: bezahlt, Code 1, 100 Cent.
- [x] Nicht angemeldet: Kassieren endet mit abgebrochen, Grund nichtAngemeldet, Code 8 (nichts an den Leser).
- [x] Fund und Fix d987563: jedes `starten` rief `SumUpState.init` erneut auf; das baut den SDK-Zustand neu auf und
      meldet SumUp still ab (nach neuer Engine: Händler keiner, Kassieren Code 8). Jetzt ein Start je Prozess; nach
      neuer Engine bleibt die Anmeldung (Händler: Händlernummer).
- [x] Vergessen: erledigt, danach Händler: keiner
- Hinweis: der Speicher meldet „Anmeldung false, Händler null“ auch bei aktiver Anmeldung (`user.lastMid` leer,
  bekanntes SDK-Verhalten); nur der Lesername ist verlässlich.

## iPhone-Leser

Gerät: iPhone 16 Pro Max, iOS 27.2.1, Leser Solo Lite  Fassung: 1.0.0 (7b985b7, Release-Bau)  Datum: 27.11.2026

- [x] Starten: gestartet
- [x] Anmelden mit Fenster: angemeldet
- [ ] Anmelden mit Token (Sandbox)
- [x] 1 EUR bezahlt
- [x] Abbruch am Leser: abgebrochen
- [ ] Ablehnung
- [x] App während der Zahlung beenden, neu starten: kein spätes Ergebnis (iOS merkt nichts). Befund 27.11.2026:
      Versuch 1 (App weg, bevor die Karte gelesen war): der Leser behält den Auftrag, schließt aber ohne die App
      nicht ab, bei SumUp keine Buchung. Versuch 2 (Karte gelesen, dann App weg): der Leser piept wie bei Erfolg und
      geht auf den Startbildschirm; bei SumUp steht die Zahlung mit Transaktionscode als „Unsuccessful“, nichts
      abgebucht. Der Erfolgston des Lesers ist also kein Beweis; die App muss den Ausgang „unklar“ zeigen und über
      die Kennung der Zahlung bei SumUp nachsehen.
- [x] Leser einrichten (Solo Lite gekoppelt)
- [x] Vergessen: erledigt, danach Händler: keiner
- [x] Anmelden vor Starten (nach Neustart): Fehler SumupNichtGestartet, kein Absturz
- Offen: Anmelden mit Token (braucht Server, Plan 3), Ablehnung (braucht ablehnende Karte)

## iPhone Tap to Pay

Gerät: iPhone 16 Pro Max, iOS 27.2.1  Fassung: 1.0.0, Beispiel-App mit Entitlement (App-ID com.kreiseck.kreiseckSumupExample)  Datum: 27.11.2026

- [x] Ohne Entitlement: Stand vor dem Anmelden nichtAngemeldet; Kassieren abgebrochen, Grund tapToPayAktivierung, Code 101
- [x] Mit Entitlement: Kassieren öffnet sofort das Tap-to-Pay-Fenster (Apples Bedingungen waren für die Apple-ID schon
      bestätigt, darum keine Einführung)
- [x] Stand prüfen: bereit
- [ ] Aktivieren (Dauer notieren) – auf diesem iPhone nicht nötig gewesen; auf einem frischen iPhone nachholen
- [ ] 1 EUR bezahlt (Apple Watch oder Karte)
- [x] Ohne Karte abgebrochen/abgelaufen: abgelehnt, iOS-Status FAILED (zweimal)
- [ ] Codes 103 und 104 nachprüfen (geraetUngeeignet) – nur mit passendem Gerät

## Android 8 (Emulator API 26)

- [ ] App startet
- [ ] `tapToPayStand` = nichtEingebaut

Ergebnis des Emulatorlaufs: siehe unten.

### Android 8 (API 26, Emulator, 27.11.2026)

- [x] App startet (Pixel-3a-Emulator, Android 8.0, google_apis arm64), kein Absturz im Protokoll (`FATAL EXCEPTION`: 0).
- [x] `tapToPayStand` = nichtEingebaut, auch `tapToPayAktivieren` antwortet nichtEingebaut.
- [x] "Starten" mit Schein-Key angetippt, Prozess lebte danach weiter. Die Ergebniszeile lag unterhalb des sichtbaren Bereichs und wurde nicht gelesen.
