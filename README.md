# kreiseck_sumup

Flutter-Plugin über die nativen SumUp-SDKs: Kartenleser (Android und iOS), Tap to Pay on iPhone und
Tap to Pay auf Android.
Das Paket kennt nur Codes und Enums; Texte und Abläufe gehören der App.

## Ausgänge einer Zahlung

`kassieren(SumupAuftrag)` wirft nach dem Start der Zahlung nie und liefert genau einen von vier Ausgängen:

- `SumupBezahlt` – Transaktionscode vorhanden; Kennung, Betrag und Währung passen zum Auftrag, soweit das SDK sie meldet
  (Tap to Pay auf Android meldet keines davon, siehe unten).
- `SumupAbgelehnt` – das SDK meldet sicher, dass die Karte abgelehnt wurde; nichts abgebucht.
- `SumupAbgebrochen` (mit `SumupGrund`) – die Zahlung kam nie bis zur Karte; nichts abgebucht.
- `SumupUnklar` – ob bezahlt wurde, ist nicht sicher. Die App muss nachfragen.

Regel: Jeder Zweifel ist `SumupUnklar`. "Nichts abgebucht" gibt es nur bei einem bekannten Code aus den Prüftabellen.
Ein Erfolg ohne Transaktionscode oder mit abweichendem Betrag, Währung oder Kennung ist ebenfalls `SumupUnklar`,
ein unbekannter neuer SDK-Code auch. Lief eine Zahlung, während die App oder die Flutter-Engine endete,
liefert `spaetesErgebnis(auftrag)` das Ergebnis nach, aber nur auf Android. Auf iOS liefert es immer `null`.
`null` heißt "nichts gemerkt": Die Zahlung bleibt dann unklar (nie "nicht bezahlt"), die App fragt nach dem
Zurückkehren erneut nach (bei SumUp bzw. beim Kunden).

## Voraussetzungen

Android:

- `minSdk 26`.
- Die App braucht wegen SumUp SDK 6.0.0 die Compose-BOM (`androidx.compose:compose-bom:2024.09.00`) und
  Core-Library-Desugaring (`com.android.tools:desugar_jdk_libs:2.1.5`), siehe `example/android/app/build.gradle.kts`.
- Der androidx.startup-`InitializationProvider` darf nicht entfernt werden: Er startet das SDK beim Prozessstart
  und richtet die Korrektur der Fensterränder ein. Die App darf `SumupRandabstand` nicht selbst eintragen.
- Das Maven-Repository `https://maven.sumup.com/releases` muss in den Repositories der App stehen
  (siehe `example/android`).
- Ab Android 12 holt die App vor der Anmeldung die Standortberechtigung ein (das SDK verlangt sie).
- Den Standortdienst von Google Play (`play-services-location`), den das SDK zur Laufzeit braucht, bringt das Paket mit.
- Tap to Pay auf Android nur mit Bau-Schalter, siehe unten; ohne ihn meldet `tapToPayStand()` `nichtEingebaut`.

iOS:

- iOS 16, CocoaPods. SumUp bietet für 6.2.1 ein Swift-Package an, dieses Plugin unterstützt Swift Package Manager noch nicht.
- In der `Info.plist` der App sind Pflicht: `NSBluetoothAlwaysUsageDescription` und `NSLocationWhenInUseUsageDescription`
  (ohne sie stürzt die App mit dem Leser ab). Empfohlen: der Hintergrundmodus `bluetooth-central`, wie SumUp ihn empfiehlt.
- Tap to Pay on iPhone braucht das Entitlement `com.apple.developer.proximity-reader.payment.acceptance`
  (bei Apple zu beantragen) und ein iPhone XS oder neuer.
- XCTest nur mit `-parallel-testing-enabled NO` auf einem eigenen Simulator ausführen.

Beide: Beim Affiliate Key bei SumUp muss die Bundle-ID (iOS) bzw. Application-ID (Android) der App eingetragen sein.

Die Beispiel-App (`example/`) ist das Werkzeug für den Gerätetest; die Liste steht in `GERAETETEST.md`.

## Tap to Pay auf Android

Das Tap-to-Pay-SDK von SumUp (1.1.7) liegt in einem eigenen Maven-Repository mit Zugangsdaten, die SumUp auf Anfrage
vergibt. Es kommt nur mit dem Bau-Schalter in die App; ohne Schalter enthält die App nichts davon.

- Gradle-Properties, nie im Repo: `kreiseckSumupTapToPay=true` schaltet ein (z. B. per `-P` im Release-Bau),
  `kreiseckSumupTtpMavenUser` und `kreiseckSumupTtpMavenPassword` sind die Zugangsdaten (z. B. in
  `~/.gradle/gradle.properties`). Fehlt mit Schalter eine davon, bricht der Bau ab und nennt die Property.
- Repository in den Repositories der App, nur für die beiden Gruppen des SDK:

  ```kotlin
  if ((findProperty("kreiseckSumupTapToPay") as String?) == "true") {
      maven {
          url = uri("https://tap-to-pay-sdk.fleet.live.sumup.net/")
          credentials {
              username = findProperty("kreiseckSumupTtpMavenUser") as String?
              password = findProperty("kreiseckSumupTtpMavenPassword") as String?
          }
          content {
              includeGroup("com.sumup.tap-to-pay")
              includeGroup("ca.amadis.agnos")
          }
      }
  }
  ```

- Gerät: Android 11 (API 30) oder neuer mit NFC. Die App bleibt bei `minSdk 26`; das Paket trägt dafür
  `tools:overrideLibrary` ein und fasst die SDK-Klassen unter Android 11 nie an (`geraetUngeeignet`).
- Token: Das SDK verlangt einen Zugriffstoken des Händlers, oft und auch mitten in einer Zahlung. Die App gibt eine
  Quelle; sie muss in 10 Sekunden antworten, sonst gilt: kein Token. Der Token lebt nur im Speicher, das Paket
  speichert und protokolliert ihn nie. Ohne Quelle meldet `tapToPayStand()` `nichtAngemeldet`. Eine neu gesetzte
  Quelle verwirft den bisherigen Token und lässt einen laufenden Abruf scheitern: die Quelle einmal setzen (etwa nach
  der Anmeldung), nicht vor jeder Zahlung. Bei einem Händlerwechsel vorher `abmelden()`, das beendet auch das SDK,
  sofern es in diesem App-Lauf schon gestartet war; läuft noch eine Zahlung, erst danach. Ist das SDK noch für den
  alten Händler angemeldet (auch nach einem App-Neustart), scheitert die erste Zahlung vor der Karte mit
  `nichtAngemeldet` (Code 202); beim nächsten Kassieren meldet das Paket das SDK neu an.

  ```dart
  await sumup.tapToPayTokenQuelle(() async {
    final t = await holeTokenVomServer();
    return t == null ? null : SumupToken(accessToken: t.wert, gueltigBis: t.ablauf);
  });
  ```

- Was das SDK mitbringt: Berechtigungen u. a. `CAMERA`, `NFC`, `HIDE_OVERLAY_WINDOWS` und Standort; rund 30 MB native
  Bibliotheken je ABI (arm64-v8a); im Manifest-Merge `android:largeHeap="true"` und ein AppCompat-Theme an der
  `<application>` (eigene Werte mit `tools:replace`).
- Die Zahlung läuft im eigenen Prozess `:tap_to_pay_process`. `Application.onCreate` der App läuft dort mit; was nur im
  Hauptprozess laufen soll, prüft den Prozessnamen.
- Echte Zahlungen nur mit nicht debugbarem Build, ohne USB-Debugging und ohne ADB-Sitzung; sonst
  `sicherheitspruefung` (SDK-Codes 301 bis 305). Das SDK merkt sich das Ergebnis, bis die App neu startet: dem Händler
  also sagen „Entwickleroptionen ausschalten und die App schließen und neu öffnen“.
- Wird das SDK nach einer gescheiterten Sicherheitsprüfung beendet (etwa durch `abmelden()`), kann die nächste Zahlung
  mit „Couldn't start Tap to Pay“ scheitern (`SumupUnklar`, Code 0). Beim nächsten
  Kassieren startet das Paket das SDK dann selbst neu; ein App-Neustart allein hilft dagegen nicht.
- Endet der Prozess der App während einer Zahlung, beendet sich der SDK-Prozess mit. Die Zahlung ist dann unklar;
  bei SumUp steht sie zuerst auf `PENDING`. Endet nur die Flutter-Engine, liefert `spaetesErgebnis` das Ergebnis nach.
- Verlässt der Händler das Zahlfenster (Startbildschirm, App-Wechsel), bricht das SDK die Zahlung ab: `SumupUnklar`,
  Code 1023. Das stehen gebliebene Fenster schließt das Paket vor der nächsten Zahlung.
- Meldet das SDK nach 7 Minuten kein Ende, liefert `kassieren` `SumupUnklar` und die Kasse ist wieder frei; kommt das
  Ergebnis später doch, liefert es `spaetesErgebnis`. Dasselbe gilt, wenn das SDK nach einem unklaren Ende doch noch
  einen Erfolg meldet; nach Ablehnung oder Abbruch liefert `spaetesErgebnis` dann `SumupUnklar` mit Transaktionscode.
- Das SDK meldet weder Betrag noch Währung noch Kennung zurück und nimmt keine Währung an: kassiert wird in der Währung
  des Händlerkontos. Die App gibt nur Aufträge in dieser Währung weiter.
- Jeder Versuch braucht eine neue `fremdKennung`, auch nach einem Abbruch (SumUp legt schon dann einen Eintrag an).
  Nach `SumupUnklar` nie mit derselben Kennung wiederholen, sondern erst klären.

## English

Flutter plugin over the native SumUp SDKs: card readers (Android and iOS) and Tap to Pay on iPhone.
`kassieren` never throws once a payment has started and returns one of four outcomes: paid, declined,
aborted (nothing charged, with a reason) or unclear. Every doubt is unclear and the app must check.

Requirements: Android minSdk 26 with the Compose BOM and core library desugaring (see the example app),
a kept androidx.startup `InitializationProvider`, location permission on Android 12+ requested by the app before login;
iOS 16 with CocoaPods; Tap to Pay on iPhone needs the Apple entitlement and an iPhone XS or newer.
The affiliate key must have the app's bundle/application ID registered at SumUp.
The app needs the Maven repository `https://maven.sumup.com/releases`; on iOS the keys `NSBluetoothAlwaysUsageDescription`
and `NSLocationWhenInUseUsageDescription` are required. `spaetesErgebnis` only delivers late results on Android; `null` means unclear, never "not paid".

Tap to Pay on Android (SumUp Tap to Pay SDK 1.1.7) is only built in with the Gradle property `kreiseckSumupTapToPay=true`
plus the SDK's Maven credentials `kreiseckSumupTtpMavenUser` and `kreiseckSumupTtpMavenPassword` (never in the repo);
the app adds SumUp's Tap to Pay repository limited to the groups `com.sumup.tap-to-pay` and `ca.amadis.agnos`
(snippet above). It needs Android 11+ with NFC; the app keeps minSdk 26. The app provides the merchant's access token
through `tapToPayTokenQuelle`, which must answer within 10 seconds; the token is kept in memory only. Setting a new source
drops the cached token and fails a fetch in flight, so set it once (e.g. after login), not before every payment;
call `abmelden()` before switching merchants, which also tears the SDK down if it was started in this app run (after a
running payment has ended). If the SDK is still bound to the previous merchant, e.g. after an app restart, the first
payment fails before the card with `nichtAngemeldet` (code 202) and the package re-registers it on the next one.
Leaving the payment window (home screen, app switch) makes the SDK cancel the payment: unclear, code 1023; the package
closes the leftover window before the next payment.
If the SDK reports no end within 7 minutes, `kassieren` returns unclear and frees the till; a result arriving later is
delivered by `spaetesErgebnis`, and so is a success reported after an unclear end (after a decline or an abort it is
delivered as unclear with the transaction code). The SDK reports neither amount nor currency nor `fremdKennung` and
takes no currency: it charges in the merchant account's currency, so only pass orders in that currency.
Every attempt needs a new `fremdKennung`; never retry an unclear payment with the same one.
The SDK adds permissions (camera, NFC, overlay, location), about 30 MB of native libraries per ABI, `largeHeap` and an
AppCompat application theme, and runs the payment in the process `:tap_to_pay_process`, where the app's
`Application.onCreate` runs as well. Live payments need a non-debuggable build without USB debugging or an ADB session.
Otherwise they fail with `sicherheitspruefung` (developer options count as well). The SDK remembers that result until the
app restarts: turn developer options off, then close and reopen the app.

## Lizenz / License

Apache License 2.0, siehe `LICENSE`. Die SumUp-SDKs (`com.sumup:merchant-sdk`, `com.sumup.tap-to-pay:utopia-sdk`, `SumUpSDK`) sind nicht Teil dieses Pakets
und unterliegen den Bedingungen von SumUp. / The SumUp SDKs are not part of this package and are subject to SumUp's own terms.
