# kreiseck_sumup

Flutter-Plugin über die nativen SumUp-SDKs: Kartenleser (Android und iOS) und Tap to Pay on iPhone.
Das Paket kennt nur Codes und Enums; Texte und Abläufe gehören der App.

## Ausgänge einer Zahlung

`kassieren(SumupAuftrag)` wirft nach dem Start der Zahlung nie und liefert genau einen von vier Ausgängen:

- `SumupBezahlt` – Transaktionscode vorhanden, Kennung, Betrag und Währung passen zum Auftrag.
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
- Android-Tap-to-Pay folgt; `tapToPayStand()` meldet auf Android `nichtEingebaut`.

iOS:

- iOS 16, CocoaPods. SumUp bietet für 6.2.1 ein Swift-Package an, dieses Plugin unterstützt Swift Package Manager noch nicht.
- In der `Info.plist` der App sind Pflicht: `NSBluetoothAlwaysUsageDescription` und `NSLocationWhenInUseUsageDescription`
  (ohne sie stürzt die App mit dem Leser ab). Empfohlen: der Hintergrundmodus `bluetooth-central`, wie SumUp ihn empfiehlt.
- Tap to Pay on iPhone braucht das Entitlement `com.apple.developer.proximity-reader.payment.acceptance`
  (bei Apple zu beantragen) und ein iPhone XS oder neuer.
- XCTest nur mit `-parallel-testing-enabled NO` auf einem eigenen Simulator ausführen.

Beide: Beim Affiliate Key bei SumUp muss die Bundle-ID (iOS) bzw. Application-ID (Android) der App eingetragen sein.

Die Beispiel-App (`example/`) ist das Werkzeug für den Gerätetest; die Liste steht in `GERAETETEST.md`.

## English

Flutter plugin over the native SumUp SDKs: card readers (Android and iOS) and Tap to Pay on iPhone.
`kassieren` never throws once a payment has started and returns one of four outcomes: paid, declined,
aborted (nothing charged, with a reason) or unclear. Every doubt is unclear and the app must check.

Requirements: Android minSdk 26 with the Compose BOM and core library desugaring (see the example app),
a kept androidx.startup `InitializationProvider`, location permission on Android 12+ requested by the app before login;
iOS 16 with CocoaPods; Tap to Pay on iPhone needs the Apple entitlement and an iPhone XS or newer.
The affiliate key must have the app's bundle/application ID registered at SumUp. Tap to Pay on Android is planned.
The app needs the Maven repository `https://maven.sumup.com/releases`; on iOS the keys `NSBluetoothAlwaysUsageDescription`
and `NSLocationWhenInUseUsageDescription` are required. `spaetesErgebnis` only delivers late results on Android; `null` means unclear, never "not paid".

## Lizenz / License

Apache License 2.0, siehe `LICENSE`. Die SumUp-SDKs (`com.sumup:merchant-sdk`, `SumUpSDK`) sind nicht Teil dieses Pakets
und unterliegen den Bedingungen von SumUp. / The SumUp SDKs are not part of this package and are subject to SumUp's own terms.
