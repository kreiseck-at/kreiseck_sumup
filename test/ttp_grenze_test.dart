import 'dart:io';

import 'package:flutter_test/flutter_test.dart';

/// Nur das echte Tor kennt die Klassen des Tap-to-Pay-SDK; alles andere übersetzt ohne sie
/// und ohne Schalter.
void main() {
  test('com.sumup.taptopay steht nur im echten Tor', () {
    final fundstellen = <String>[];
    for (final ordner in ['android/src/main', 'android/src/mitTapToPay', 'android/src/ohneTapToPay']) {
      for (final f in Directory(ordner).listSync(recursive: true).whereType<File>()) {
        if (!f.path.endsWith('.kt')) continue;
        if (f.readAsStringSync().contains('com.sumup.taptopay')) fundstellen.add(f.path);
      }
    }
    expect(fundstellen, ['android/src/mitTapToPay/kotlin/com/kreiseck/sumup/EchtesTapToPayTor.kt']);
  });
}
