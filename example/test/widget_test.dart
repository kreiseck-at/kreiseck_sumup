import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:kreiseck_sumup/kreiseck_sumup.dart';
import 'package:kreiseck_sumup_example/main.dart';
import 'package:shared_preferences/shared_preferences.dart';

/// Merkt sich, wonach „Spätes Ergebnis“ gefragt hat; ruft nie das Gerät.
class _FalschesSumup extends KreiseckSumup {
  SumupAuftrag? gefragt;

  @override
  Future<SumupAusgang?> spaetesErgebnis(SumupAuftrag auftrag) async {
    gefragt = auftrag;
    return null;
  }
}

void main() {
  testWidgets('Beispiel-App zeigt die Knöpfe', (tester) async {
    SharedPreferences.setMockInitialValues({});
    await tester.pumpWidget(const BeispielApp());
    for (final t in ['Starten', 'Tap to Pay prüfen', 'Kassieren', 'Vergessen']) {
      expect(find.text(t), findsOneWidget);
    }
    expect(find.byType(TextField), findsNWidgets(3));
  });

  testWidgets('nach einem Neustart fragt „Spätes Ergebnis“ nach der gemerkten Zahlung', (tester) async {
    SharedPreferences.setMockInitialValues({
      'beispiel.letzterAuftrag': ['250', 'test-42-1', 'leser'],
    });
    final sumup = _FalschesSumup();
    await tester.pumpWidget(MaterialApp(home: Startseite(sumup: sumup)));
    await tester.pumpAndSettle();

    await tester.ensureVisible(find.text('Spätes Ergebnis'));
    await tester.pumpAndSettle();
    await tester.tap(find.text('Spätes Ergebnis'));
    await tester.pumpAndSettle();

    expect(sumup.gefragt?.fremdKennung, 'test-42-1');
    expect(sumup.gefragt?.betragCent, 250);
    expect(sumup.gefragt?.weg, ZahlWeg.leser);
    expect(find.textContaining('nichts gemerkt'), findsOneWidget);
  });
}
