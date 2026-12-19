import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:kreiseck_sumup/kreiseck_sumup.dart';
import 'package:kreiseck_sumup_example/main.dart';
import 'package:shared_preferences/shared_preferences.dart';

/// Merkt sich, wonach „Spätes Ergebnis“ gefragt hat; ruft nie das Gerät.
class _FalschesSumup extends KreiseckSumup {
  SumupAuftrag? gefragt;
  final quellen = <SumupTokenQuelle?>[];

  @override
  Future<void> tapToPayTokenQuelle(SumupTokenQuelle? quelle) async => quellen.add(quelle);

  @override
  Future<SumupAusgang?> spaetesErgebnis(SumupAuftrag auftrag) async {
    gefragt = auftrag;
    return null;
  }
}

/// Die Startseite ist eine lange Liste; ein hoher Bildschirm baut alle Knöpfe.
void _hoch(WidgetTester tester) {
  tester.view.physicalSize = const Size(1080, 3000);
  tester.view.devicePixelRatio = 1.0;
  addTearDown(tester.view.reset);
}

void main() {
  test('Ausgang zeigt nur, was das SDK geliefert hat', () {
    // Tap to Pay auf Android liefert weder Code noch Betrag noch Währung.
    expect(ausgangText(const SumupBezahlt(transaktionsCode: 'TX1')), 'bezahlt, Transaktion TX1');
    expect(
      ausgangText(const SumupBezahlt(transaktionsCode: 'TX1', code: 1, betragCent: 100, waehrung: 'EUR')),
      'bezahlt, Code 1, 100 Cent EUR, Transaktion TX1',
    );
    expect(ausgangText(const SumupAbgebrochen(grund: SumupGrund.vorDerKarte)), 'abgebrochen, Grund vorDerKarte');
    expect(ausgangText(const SumupAbgelehnt(code: 2)), 'abgelehnt, Code 2');
    expect(ausgangText(const SumupUnklar()), 'unklar');
    expect(ausgangText(const SumupUnklar(code: 7, betragAbweichend: true)), 'unklar, Code 7, Betrag abweichend');
  });

  testWidgets('Beispiel-App zeigt die Knöpfe', (tester) async {
    _hoch(tester);
    SharedPreferences.setMockInitialValues({});
    await tester.pumpWidget(const BeispielApp());
    for (final t in ['Starten', 'Token setzen', 'Tap to Pay prüfen', 'Kassieren', 'Vergessen']) {
      expect(find.text(t), findsOneWidget);
    }
    expect(find.byType(TextField), findsNWidgets(4));
  });

  testWidgets('nach einem Neustart fragt „Spätes Ergebnis“ nach der gemerkten Zahlung', (tester) async {
    _hoch(tester);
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

  testWidgets('„Token setzen“ gibt den Zugriffstoken als Quelle, leer löscht sie', (tester) async {
    _hoch(tester);
    SharedPreferences.setMockInitialValues({});
    final sumup = _FalschesSumup();
    await tester.pumpWidget(MaterialApp(home: Startseite(sumup: sumup)));
    await tester.pumpAndSettle();

    final feld = find.widgetWithText(TextField, 'Zugriffstoken');
    expect(tester.widget<TextField>(feld).obscureText, isTrue);
    await tester.enterText(feld, ' tok-geheim ');
    await tester.ensureVisible(find.text('Token setzen'));
    await tester.tap(find.text('Token setzen'));
    await tester.pumpAndSettle();
    expect(sumup.quellen, hasLength(1));
    final token = await sumup.quellen.single!();
    expect(token?.accessToken, 'tok-geheim');
    expect(find.textContaining('Token gesetzt'), findsOneWidget);

    await tester.enterText(feld, '');
    await tester.tap(find.text('Token setzen'));
    await tester.pumpAndSettle();
    expect(sumup.quellen.last, isNull);
    expect(find.textContaining('Token gelöscht'), findsOneWidget);
  });

  testWidgets('ein vorbelegter Zugriffstoken steht nach dem Start im Feld und wird gesetzt', (tester) async {
    _hoch(tester);
    SharedPreferences.setMockInitialValues({});
    final sumup = _FalschesSumup();
    await tester.pumpWidget(
      MaterialApp(
        home: Startseite(sumup: sumup, zugriffVorgabe: 'tok-vorgabe'),
      ),
    );
    await tester.pumpAndSettle();

    await tester.ensureVisible(find.text('Token setzen'));
    await tester.tap(find.text('Token setzen'));
    await tester.pumpAndSettle();
    final token = await sumup.quellen.single!();
    expect(token?.accessToken, 'tok-vorgabe');
  });

  testWidgets('der vorbelegte Zugriffstoken steht auch im Feld für die Anmeldung', (tester) async {
    _hoch(tester);
    SharedPreferences.setMockInitialValues({});
    await tester.pumpWidget(MaterialApp(home: Startseite(sumup: _FalschesSumup(), zugriffVorgabe: 'tok-vorgabe')));
    await tester.pumpAndSettle();

    final feld = tester.widget<TextField>(find.widgetWithText(TextField, 'Token'));
    expect(feld.controller?.text, 'tok-vorgabe');
    expect(feld.obscureText, isTrue);
  });

  testWidgets('die Wahl Leser oder Tap to Pay überlebt einen Neustart', (tester) async {
    _hoch(tester);
    SharedPreferences.setMockInitialValues({});
    await tester.pumpWidget(MaterialApp(home: Startseite(sumup: _FalschesSumup())));
    await tester.pumpAndSettle();
    SegmentedButton<ZahlWeg> wahl() => tester.widget(find.byType(SegmentedButton<ZahlWeg>));
    expect(wahl().selected, {ZahlWeg.leser});

    await tester.ensureVisible(find.text('Tap to Pay'));
    await tester.tap(find.text('Tap to Pay'));
    await tester.pumpAndSettle();
    expect(wahl().selected, {ZahlWeg.tapToPay});
    expect((await SharedPreferences.getInstance()).getString('beispiel.weg'), 'tapToPay');

    // Neustart: neue Seite, derselbe Gerätespeicher.
    await tester.pumpWidget(const SizedBox());
    await tester.pumpWidget(MaterialApp(home: Startseite(sumup: _FalschesSumup())));
    await tester.pumpAndSettle();
    expect(wahl().selected, {ZahlWeg.tapToPay});
  });
}
