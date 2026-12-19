import 'dart:convert';
import 'dart:io';

import 'package:flutter_test/flutter_test.dart';
import 'package:kreiseck_sumup/src/einstufung.dart';
import 'package:kreiseck_sumup/src/nativ.g.dart';
import 'package:kreiseck_sumup/src/typen.dart';

ZahlungRoh _roh(Map<String, dynamic> j) => ZahlungRoh(
      erfolg: j['erfolg'] as bool?,
      transaktionsCode: j['transaktionsCode'] as String?,
      betragCent: j['betragCent'] as int?,
      waehrung: j['waehrung'] as String?,
      haendler: j['haendler'] as String?,
      fremdKennung: j['fremdKennung'] as String?,
      androidCode: j['androidCode'] as int?,
      iosFehler: j['iosFehler'] as String?,
      iosFehlerCode: j['iosFehlerCode'] as int?,
      iosStatus: j['iosStatus'] as String?,
      ohneErgebnis: j['ohneErgebnis'] as bool? ?? false,
      keinFenster: j['keinFenster'] as bool? ?? false,
      laeuftSchon: j['laeuftSchon'] as bool? ?? false,
      ttpEreignis: j['ttpEreignis'] as String?,
      ttpKarteGesehen: j['ttpKarteGesehen'] as bool? ?? false,
      ttpFehlerCode: j['ttpFehlerCode'] as int?,
      transaktion: <String?, Object?>{
        ...((j['transaktion'] as Map<String, dynamic>?) ?? {}),
      },
    );

String _art(SumupAusgang a) => switch (a) {
      SumupBezahlt() => 'bezahlt',
      SumupAbgelehnt() => 'abgelehnt',
      SumupAbgebrochen() => 'abgebrochen',
      SumupUnklar() => 'unklar',
    };

void main() {
  final dateien = <String, (SumupPlattform, ZahlWeg)>{
    'einstufung-android-leser.json': (SumupPlattform.android, ZahlWeg.leser),
    'einstufung-ios-leser.json': (SumupPlattform.ios, ZahlWeg.leser),
    'einstufung-ios-tap-to-pay.json': (SumupPlattform.ios, ZahlWeg.tapToPay),
    'einstufung-android-tap-to-pay.json': (SumupPlattform.android, ZahlWeg.tapToPay),
  };

  dateien.forEach((datei, kontext) {
    final faelle = jsonDecode(File('test/fixtures/$datei').readAsStringSync()) as List<dynamic>;
    group(datei, () {
      for (final f in faelle.cast<Map<String, dynamic>>()) {
        test(f['fall'] as String, () {
          final a = f['auftrag'] as Map<String, dynamic>;
          final auftrag = SumupAuftrag(
            betragCent: a['betragCent'] as int,
            fremdKennung: a['fremdKennung'] as String,
            waehrung: a['waehrung'] as String,
            weg: kontext.$2,
          );
          final aus = einstufen(_roh(f['roh'] as Map<String, dynamic>), auftrag: auftrag, plattform: kontext.$1);
          expect(_art(aus), f['ausgang']);
          if (aus is SumupAbgebrochen) {
            expect(aus.grund.name, f['grund']);
          }
          if (aus is SumupUnklar) {
            expect(aus.betragAbweichend, f['betragAbweichend'] ?? false);
          }
        });
      }
    });
  });

  test('SumupBezahlt.transaktion enthält nur Text und Zahl', () {
    final roh = _roh({
      'erfolg': true,
      'transaktionsCode': 'TAAAA1234',
      'betragCent': 1250,
      'waehrung': 'EUR',
      'fremdKennung': 'kk-test-1',
      'transaktion': {
        'transactionCode': 'TAAAA1234',
        'amount': 12.5,
        'currency': 'EUR',
        'cardType': 'VISA',
        'installments': 1,
        'paymentType': {'verschachtelt': 'x'},
        'entryMode': ['a'],
        'vatAmount': true,
        'unbekannterSchluessel': 'x',
        'accessToken': 'geheim',
      },
    });
    final aus = einstufen(
      roh,
      auftrag: const SumupAuftrag(betragCent: 1250, fremdKennung: 'kk-test-1'),
      plattform: SumupPlattform.android,
    ) as SumupBezahlt;
    expect(aus.transaktion, {
      'transactionCode': 'TAAAA1234',
      'amount': 12.5,
      'currency': 'EUR',
      'cardType': 'VISA',
      'installments': 1,
    });
  });

  test('Android-Tap-to-Pay liest den Lesercode nie', () {
    const auftrag = SumupAuftrag(betragCent: 1250, fremdKennung: 'kk-test-1', weg: ZahlWeg.tapToPay);
    final a = einstufen(_roh({'erfolg': false, 'androidCode': 2}),
        auftrag: auftrag, plattform: SumupPlattform.android);
    expect(a, isA<SumupUnklar>());
    final b = einstufen(_roh({'erfolg': false, 'androidCode': 5}),
        auftrag: auftrag, plattform: SumupPlattform.android);
    expect(b, isA<SumupUnklar>());
  });

  test('Android-Tap-to-Pay: Unklar trägt Transaktionscode, Händler und Fehlercode', () {
    const auftrag = SumupAuftrag(betragCent: 1250, fremdKennung: 'kk-test-1', weg: ZahlWeg.tapToPay);
    final a = einstufen(
        _roh({
          'ttpEreignis': 'unbekannt',
          'transaktionsCode': 'TA2',
          'haendler': 'MXXX0001',
          'ttpKarteGesehen': true,
        }),
        auftrag: auftrag,
        plattform: SumupPlattform.android) as SumupUnklar;
    expect(a.transaktionsCode, 'TA2');
    expect(a.haendler, 'MXXX0001');
    final g = einstufen(_roh({'ttpEreignis': 'gescheitert', 'ttpFehlerCode': 1002, 'ttpKarteGesehen': true}),
        auftrag: auftrag, plattform: SumupPlattform.android);
    expect(g.code, 1002);
    final ab = einstufen(_roh({'ttpEreignis': 'ausnahme', 'ttpFehlerCode': 302}),
        auftrag: auftrag, plattform: SumupPlattform.android);
    expect(ab.code, 302);
  });

  test('Android-Tap-to-Pay: Bezahlt ohne Betrag, mit Händler und Transaktion', () {
    const auftrag = SumupAuftrag(betragCent: 1250, fremdKennung: 'kk-test-1', weg: ZahlWeg.tapToPay);
    final a = einstufen(
        _roh({
          'erfolg': true,
          'transaktionsCode': 'TA1',
          'haendler': 'MXXX0001',
          'ttpEreignis': 'fertig',
          'ttpKarteGesehen': true,
          'transaktion': {'transactionCode': 'TA1', 'cardType': 'debit', 'cardLastDigits': '6902'},
        }),
        auftrag: auftrag,
        plattform: SumupPlattform.android) as SumupBezahlt;
    expect(a.transaktionsCode, 'TA1');
    expect(a.haendler, 'MXXX0001');
    expect(a.betragCent, isNull);
    expect(a.code, isNull);
    expect(a.transaktion, {'transactionCode': 'TA1', 'cardType': 'debit', 'cardLastDigits': '6902'});
  });

  test('Codes je Plattform', () {
    const auftrag = SumupAuftrag(betragCent: 1250, fremdKennung: 'kk-test-1');
    final a = einstufen(_roh({'erfolg': false, 'androidCode': 2}),
        auftrag: auftrag, plattform: SumupPlattform.android);
    expect(a.code, 2);
    final i = einstufen(_roh({'erfolg': false, 'iosFehler': 'activationNeeded', 'iosFehlerCode': 7}),
        auftrag: auftrag, plattform: SumupPlattform.ios);
    expect(i.code, 7);
    final b = einstufen(
        _roh({'erfolg': true, 'transaktionsCode': 'T1', 'androidCode': 1, 'iosFehlerCode': 4}),
        auftrag: auftrag,
        plattform: SumupPlattform.ios);
    expect(b.code, isNull);
  });
}
