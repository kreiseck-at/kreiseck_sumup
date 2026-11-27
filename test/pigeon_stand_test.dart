import 'dart:io';

import 'package:flutter_test/flutter_test.dart';

void main() {
  test('erzeugter Code passt zu pigeons/sumup.dart', () async {
    final r = await Process.run(
        'dart', ['run', 'pigeon', '--input', 'pigeons/sumup.dart'],
        workingDirectory: '.');
    expect(r.exitCode, 0, reason: '${r.stdout}\n${r.stderr}');
    final diff = await Process.run('git', [
      'diff',
      '--exit-code',
      '--',
      'lib/src/nativ.g.dart',
      'android/src/main/kotlin/com/kreiseck/sumup/Nativ.g.kt',
      'ios/Classes/Nativ.g.swift',
    ]);
    expect(diff.exitCode, 0,
        reason:
            'erzeugte Dateien weichen ab: dart run pigeon neu laufen lassen und einchecken');
  });
}
