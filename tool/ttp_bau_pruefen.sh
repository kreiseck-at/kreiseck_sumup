#!/usr/bin/env bash
# Baut die Beispiel-App als Release einmal ohne und einmal mit Tap to Pay auf Android
# und prüft, was im APK landet. Der Bau mit Schalter braucht den Zugang als
# Gradle-Properties kreiseckSumupTtpMavenUser/kreiseckSumupTtpMavenPassword
# (~/.gradle/gradle.properties oder ORG_GRADLE_PROJECT_… in der Umgebung).
# Nur ohne Schalter: tool/ttp_bau_pruefen.sh ohne
set -euo pipefail

cd "$(dirname "$0")/../example"
apk=build/app/outputs/flutter-apk/app-release.apk
sdk_ordner=${ANDROID_HOME:-${ANDROID_SDK_ROOT:-$HOME/Library/Android/sdk}}
aapt2="$(ls -d "$sdk_ordner"/build-tools/* | sort -V | tail -1)/aapt2"

# Kennzeichen des SDK im APK: Rechte aus seinem Manifest und seine eigene native Bibliothek.
merkmale() {
  local rechte inhalt
  rechte=$("$aapt2" dump permissions "$apk")
  inhalt=$(unzip -l "$apk")
  grep -q "android.permission.CAMERA" <<<"$rechte" && echo CAMERA
  grep -q "android.permission.HIDE_OVERLAY_WINDOWS" <<<"$rechte" && echo HIDE_OVERLAY_WINDOWS
  grep -q "lib/arm64-v8a/libmpoc.so" <<<"$inhalt" && echo libmpoc.so
  return 0
}

flutter build apk --release >/dev/null
ohne=$(merkmale)
if [ -n "$ohne" ]; then
  echo "FEHLER: ohne Schalter steckt Tap to Pay im APK: $(echo $ohne)" >&2
  exit 1
fi
echo "ohne Schalter: kein Tap to Pay im APK"

[ "${1:-}" = "ohne" ] && { echo OK; exit 0; }

flutter build apk --release -P kreiseckSumupTapToPay=true >/dev/null
mit=$(merkmale)
for m in CAMERA HIDE_OVERLAY_WINDOWS libmpoc.so; do
  if ! grep -qx "$m" <<<"$mit"; then
    echo "FEHLER: mit Schalter fehlt $m im APK" >&2
    exit 1
  fi
done
echo "mit Schalter: Tap to Pay im APK (CAMERA, HIDE_OVERLAY_WINDOWS, libmpoc.so)"

# Room ruft den leeren Konstruktor der erzeugten Datenbank per Reflexion auf (WorkManager
# aus dem SDK: WorkDatabase_Impl, beim App-Start). Entfernt R8 ihn, stürzt die App sofort ab.
nutzung=build/app/outputs/mapping/release/usage.txt
if [ ! -f "$nutzung" ]; then
  echo "FEHLER: $nutzung fehlt, R8 lief nicht" >&2
  exit 1
fi
weg=$(awk '/^[^ \t].*:$/ { k = $0; next } /<init>\(\)$/ && k ~ /_Impl:$/ { print k }' "$nutzung" | sort -u)
if [ -n "$weg" ]; then
  echo "FEHLER: R8 hat den leeren Konstruktor entfernt: $(echo $weg)" >&2
  exit 1
fi
echo "mit Schalter: Room-Datenbanken behalten ihren leeren Konstruktor"
echo OK
