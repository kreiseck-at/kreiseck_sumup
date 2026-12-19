# Gerätetest

Je Zeile Gerät, Fassung und Datum eintragen. Werkzeug: die Beispiel-App in `example/`.

## Android-Leser (Air / Solo Lite)

Gerät: Galaxy A54 (SM-A546B), Android 17, Leser Solo Lite (UL924)  Fassung: 1.0.0 (d987563, Debug-Bau)  Datum: 27.11.2026

- [x] Starten: gestartet
- [x] Anmelden mit Fenster: angemeldet (Code 1)
- [x] Anmelden mit Token (Sandbox, API-Schlüssel, 19.12.2026): angemeldet ohne SumUp-Fenster, Händler erkannt; danach
      1 EUR mit dem Solo Lite bezahlt, bei SumUp `SUCCESSFUL`. Offen: dasselbe mit einem OAuth-Token.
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
- [x] Anmelden mit Token (Sandbox, API-Schlüssel, 19.12.2026, Fassung 1.1.0): angemeldet ohne SumUp-Fenster, auch nach
      einem App-Neustart; danach 1 EUR mit dem Solo Lite bezahlt, bei SumUp `SUCCESSFUL`. Offen: dasselbe mit einem
      OAuth-Token.
- [x] Karte nicht vorhalten (19.12.2026, Fassung 1.1.0): SumUp bricht ab („This card has not been charged“), abgelehnt,
      iOS-Status FAILED, bei SumUp `FAILED`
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
- Offen: Ablehnung (braucht ablehnende Karte)

## iPhone Tap to Pay

Gerät: iPhone 16 Pro Max, iOS 27.2.1  Fassung: 1.0.0, Beispiel-App mit Entitlement (App-ID com.kreiseck.kreiseckSumupExample)  Datum: 27.11.2026

- [x] Ohne Entitlement: Stand vor dem Anmelden nichtAngemeldet; Kassieren abgebrochen, Grund tapToPayAktivierung, Code 101
- [x] Mit Entitlement: Kassieren öffnet sofort das Tap-to-Pay-Fenster (Apples Bedingungen waren für die Apple-ID schon
      bestätigt, darum keine Einführung)
- [x] Stand prüfen: bereit
- [x] Aktivieren (19.12.2026, Fassung 1.1.0, Sandbox-Händler): vorher Stand aktivierungNoetig, Kassieren abgebrochen mit
      Grund tapToPayAktivierung, Code 101; nach der Einrichtung im SumUp-Fenster Stand bereit, Dauer 28 s. Die
      Aktivierung gilt je Händler und übersteht einen App-Neustart.
- [x] 1 EUR bezahlt (19.12.2026, Fassung 1.1.0, Sandbox): bei SumUp `SUCCESSFUL`, kontaktlos
- [x] Im Kartenfenster abbrechen (19.12.2026): abgelehnt, iOS-Status FAILED, bei SumUp `FAILED`, nichts belastet. Die App
      war währenddessen kurz im Hintergrund, das Kartenfenster blieb offen.
- [x] Ohne Karte abgebrochen/abgelaufen: abgelehnt, iOS-Status FAILED (zweimal)
- [ ] Codes 103 und 104 nachprüfen (geraetUngeeignet) – nur mit passendem Gerät

## Android Tap to Pay

Gerät: Galaxy A54 (SM-A546B), Android 17  Fassung: 1.1.0 (a4d8e23 bis af3de33, Release-Bau mit
`kreiseckSumupTapToPay=true`)
Datum: 18.12.2026

Rauchlauf mit Sandbox-Händler, USB-Debugging an (die Sandbox lässt das zu; live bricht das SDK dann schon beim
Zahlungsstart ab):

- [x] App startet ohne Absturz. Fund und Fix 2120b08: R8 hatte den leeren Konstruktor von `WorkDatabase_Impl`
      entfernt (WorkManager aus dem SDK), die App stürzte schon beim Start ab.
- [x] Token setzen, Stand: bereit (SDK-Start und Token-Abruf über das echte SDK). Fund und Fix a4d8e23: der Dienst im
      Prozess `:tap_to_pay_process` stürzte beim Start ab, weil R8 Teile des SDK entfernt hatte, die dessen nativer Teil
      per Reflexion braucht. Seit SDK 1.1.7 schalten dessen Regeln das Schrumpfen nicht mehr ab.
- [x] Kassieren ohne Starten: Fehler SumupNichtGestartet (der Affiliate Key kommt über Starten).
- [x] Kassieren über Tap to Pay: das SumUp-Fenster wartet auf die Karte (NFC im Lesemodus); Zurück → abgebrochen,
      Grund vorDerKarte, Code null.
- [x] 1 EUR in der Sandbox mit Karte, zweimal: bezahlt mit Transaktionscode, bei SumUp `SUCCESSFUL`, kontaktlos.
      Ohne PIN (Betrag unter der Grenze).
- [x] PIN-Eingabe im Release-Bau (Sandbox, 60 EUR, Plastikkarte, 19.12.2026): PIN-Abfrage kommt, bezahlt, bei SumUp
      `SUCCESSFUL` mit Online-PIN. 60 EUR mit Apple Pay: bezahlt, ohne PIN-Abfrage (Apple Pay prüft am Gerät des
      Zahlers).
- [x] PIN-Eingabe mit Entwickleroptionen an: auch in der Sandbox verweigert (`PinDeveloperModeEnabled`), SumUp zeigt
      „Couldn't start Tap to Pay“; Ereignis gescheitert 1024, Einstufung unklar, bei SumUp `FAILED`
- [x] Händlerwechsel ohne Abmelden (App neu gestartet, Token eines anderen Händlers): Kassieren bricht vor der Karte ab,
      Grund nichtAngemeldet, Code 202 (401 von SumUp). Nach Vergessen geht es.
- [x] Dasselbe ohne Vergessen (19.12.2026, Fassung mit Neuanmeldung nach 202): erste Zahlung 202 vor der Karte, die
      zweite läuft schon über den neuen Händler. Auch zurück, nach einer gescheiterten Sicherheitsprüfung (301) und
      App-Neustart: erste Zahlung unklar (Code 0), ab der zweiten das Karten-Fenster; bei SumUp nichts gebucht.
- [x] Kassieren, Abbrechen, Vergessen, zweimal Kassieren (19.12.2026, dieselbe Fassung): jedes Mal das Karten-Fenster,
      Abbruch bleibt „abgebrochen“
- [x] Karten-Fenster über den Startbildschirm verlassen (19.12.2026): das SDK bricht die Zahlung sofort ab (Ereignis
      gescheitert, Code 1023, unklar; bei SumUp `FAILED`), sein Fenster bleibt in einer eigenen Aufgabe stehen. Fund: das
      nächste Kassieren holte nur dieses Fenster nach vorne, das SDK meldete dafür kein Ereignis, die Kasse wartete bis
      zur Wache. Fix: das Paket schließt das alte Fenster vor der nächsten Zahlung; dreimal hintereinander geprüft.
- [x] Zwei Zahlungen direkt hintereinander (Sandbox, je 1 EUR, 19.12.2026, Fassung mit dem Schließen alter Fenster):
      beide bezahlt, bei SumUp `SUCCESSFUL`, kontaktlos
- [x] Neue Zahlung, während eine hängende noch offen ist (Probe-Bau mit kurzer Wache, 19.12.2026): die Ereignisse der
      neuen kommen nur bei ihr an, die hängende bekommt keines davon
- [x] Karte nicht vorhalten, bis die Wartezeit des SDK abläuft: nach rund 240 s zeigt das SDK „Transaction cancelled,
      Timeout“; Ereignis gescheitert, Code 1024 (CardReadFailed), Einstufung unklar. Bei SumUp `FAILED`, wie jeder
      Versuch ohne Karte. Fund und Fix af3de33: nach gut einer Minute fror Android den App-Prozess ein (die
      Kartenseite läuft im Prozess des SDK). Das Ergebnis des SDK beendete dann beide Prozesse („Sync transaction
      while frozen“), das Ergebnis war verloren und die App startete neu. Ein gestarteter Dienst hält den App-Prozess
      jetzt bis zum Ende des Zahlungsablaufs; geprüft mit 86 s Wartezeit und Zurück (gleicher Prozess, abgebrochen)
      und mit dem Ablauf nach 240 s. Das OK auf der Ablaufseite ruft die App nicht mehr auf.
- [x] Mit Zurück schließen, neu öffnen: kein Fehler 108.
- [x] Vergessen (meldet ab, beendet das SDK), Stand bereit, Kassieren: das SDK startet neu, kein Fehler 109; Zurück →
      abgebrochen.
- [x] NFC aus (in den Einstellungen umgeschaltet; `svc nfc` ist ab Android 17 von der Shell aus gesperrt): Stand
      nfcAus; Kassieren → abgebrochen, Grund nfcAus, ohne SumUp-Fenster. NFC wieder an: Stand bereit. Die App lief
      dabei im selben Prozess weiter.
- [x] Karte erst nach 80 s vorhalten: bezahlt mit Transaktionscode, bei SumUp `SUCCESSFUL`, kontaktlos. Der App-Prozess
      blieb während des Wartens wach (Dienst-Prozessstatus, nicht eingefroren) und nach der Zahlung derselbe; der
      Haltedienst lief danach nicht mehr.

Live, Entwickleroptionen und USB-Debugging aus (der Inhaber bedient; Release-Bau mit Schalter, Token per
`--dart-define-from-file` vorbelegt, weil ohne Kabel niemand ihn eintippen kann; 18.12.2026, gezahlt mit Apple Pay):

- [x] Entwickleroptionen an (USB-Debugging an oder aus): SumUp zeigt „Couldn't start Tap to Pay“
      (`AttestationException$UsbDebuggingEnabled`); Ereignis abgebrochen, Grund sicherheitspruefung, Code 301; bei
      SumUp kein Vorgang. Das SDK merkt sich das Ergebnis in seinem laufenden Prozess: nach dem Ausschalten der
      Entwickleroptionen scheiterte jede weitere Zahlung gleich, bis der SDK-Prozess neu startete (App neu gestartet).
- [x] Nach 301 das SDK beenden und neu starten (ohne App-Neustart), Entwickleroptionen aus: SumUp zeigt „Couldn't start
      Tap to Pay … try later“ (`KeyBinding`, bei uns Code 0, unklar), kein Vorgang bei SumUp. Ein App-Neustart hilft
      nicht, Vergessen schon. Am Kabel (Entwickleroptionen an) wiederholt: jedes Beenden nach einer 301 wechselt
      zwischen 301 und `KeyBinding`, unabhängig von der Pause dazwischen. Das Paket beendet das SDK nach 301 deshalb
      nicht selbst.
- [x] Nach `KeyBinding` noch einmal Kassieren (19.12.2026): das Paket startet das SDK neu, das Karten-Fenster kommt, die App
      läuft im selben Prozess weiter. Direkt nach dem Beenden meldet das SDK einmal 107, der zweite Start gelingt.
- [x] Zweimal hintereinander Vergessen, Stand, Kassieren, ohne 301 davor (19.12.2026): jedes Mal das Karten-Fenster
- [x] Stand: bereit
- [x] 1 EUR bezahlt, bei SumUp `SUCCESSFUL`, kontaktlos
- [x] Abbruch vor der Karte: abgebrochen, Grund vorDerKarte; bei SumUp `FAILED`
- [x] Das SumUp-Fenster nach dem Abbruch aus der App-Übersicht wieder öffnen: SumUp lehnt den schon verwendeten Auftrag
      ab („Zahlung bereits vorhanden“), kein neuer Vorgang
- [ ] NFC aus: live nicht umgeschaltet (in der Sandbox geprüft)
- [x] Host-Prozess während der Zahlung beenden (in der Sandbox per `am force-stop`, vor der Karte, 19.12.2026):
      SumUp-Fenster schließt mit, beide Prozesse weg, nach dem Neustart kein spätes Ergebnis; bei SumUp `PENDING`, nach
      rund 6 min `FAILED`
- [x] Karte nicht vorhalten, bis die Wartezeit des SDK abläuft: nach 240 s „Transaction cancelled“, OK; Ereignis
      gescheitert 1024 (CardReadFailed, TechnoPollingStopped), Einstufung unklar; bei SumUp `FAILED`
- [x] Mit Zurück schließen, neu öffnen: kein Fehler 108, das SumUp-Fenster öffnet sich im selben SDK-Prozess. Die
      Zahlung danach brach nach 4 s mit „Interrupted“ ab, vermutlich weil die Zahlseite verlassen wurde; bei SumUp
      `FAILED`
- [ ] Nur `:tap_to_pay_process` beenden, während die App lebt: spätestens nach der Wache (420 s) „unklar“, die Kasse
      ist danach wieder frei (ohne Kabel nicht auslösbar)
- [x] Abmelden, Stand, 1 EUR: bezahlt, kein Fehler 109 (neuer SDK-Prozess)
- [x] Gleich beim ersten Ton wegziehen: mit Apple Pay trotzdem bezahlt, `SUCCESSFUL`
- [x] Leserzahlung (Solo Lite) im selben Bau (live, 1 EUR kontaktlos, 19.12.2026): bezahlt, bei SumUp `SUCCESSFUL`,
      zurückgebucht. Vor der Zahlung hat das SumUp-Fenster die Firmware des Lesers aktualisiert.
- [x] Rückbuchungen: alle drei bezahlten Testzahlungen per API zurückgebucht (`REFUNDED`)

## Android 8 (Emulator API 26)

- [ ] App startet
- [ ] `tapToPayStand` = nichtEingebaut

Ergebnis des Emulatorlaufs: siehe unten.

### Android 8 (API 26, Emulator, 27.11.2026)

- [x] App startet (Pixel-3a-Emulator, Android 8.0, google_apis arm64), kein Absturz im Protokoll (`FATAL EXCEPTION`: 0).
- [x] `tapToPayStand` = nichtEingebaut, auch `tapToPayAktivieren` antwortet nichtEingebaut.
- [x] "Starten" mit Schein-Key angetippt, Prozess lebte danach weiter. Die Ergebniszeile lag unterhalb des sichtbaren Bereichs und wurde nicht gelesen.

### Android 8 (API 26, Emulator, 18.12.2026, Release mit Tap to Pay)

- [x] Release-Bau mit `kreiseckSumupTapToPay=true` (a4d8e23) startet (Pixel-3a-Profil, Android 8.0.0, google_apis
      arm64), kein Absturz der App.
- [x] `tapToPayStand` = geraetUngeeignet.
- Kassieren über Tap to Pay hier nicht geprüft: der Emulator fror zweimal ein (Lücken im Log, danach beendete der
      Watchdog `system_server`; die App war nicht beteiligt). Der Weg ist in `KassierenTapToPayTest` mit API 26
      abgedeckt (geraetUngeeignet, nichts an das SDK).
- Hinweis: das Emulator-Profil braucht Grafikbeschleunigung (`hw.gpu.enabled = yes`), sonst dauert jede Eingabe
  mehrere Sekunden.
