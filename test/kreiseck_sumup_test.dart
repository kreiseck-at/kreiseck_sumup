import 'dart:async';

import 'package:flutter/services.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:kreiseck_sumup/kreiseck_sumup.dart';
import 'package:kreiseck_sumup/src/nativ.g.dart';

class _FalschesNativ implements SumupNativ {
  final aufrufe = <String>[];
  Future<ZahlungRoh> Function(ZahlAuftrag)? kassierenAntwort;
  ZahlungRoh? spaet;
  Object? speicherFehler;
  Object? standFehler;
  TapToPayRoh stand = TapToPayRoh(eingebaut: true);
  final quellen = <bool>[];
  Object? quelleFehler;

  @override
  Future<void> tapToPayQuelle(bool gesetzt) async {
    aufrufe.add('tapToPayQuelle');
    quellen.add(gesetzt);
    if (quelleFehler != null) throw quelleFehler!;
  }

  @override
  Future<bool> starten(String affiliateKey) async {
    aufrufe.add('starten');
    return true;
  }

  @override
  Future<ZahlungRoh> kassieren(ZahlAuftrag auftrag) {
    aufrufe.add('kassieren');
    return kassierenAntwort!(auftrag);
  }

  @override
  Future<SpeicherDaten> speicher() async {
    aufrufe.add('speicher');
    if (speicherFehler != null) throw speicherFehler!;
    return SpeicherDaten(lesbar: true, anmeldung: true);
  }

  @override
  Future<TapToPayRoh> tapToPayStand() async {
    aufrufe.add('tapToPayStand');
    if (standFehler != null) throw standFehler!;
    return stand;
  }

  @override
  Future<ZahlungRoh?> spaetesErgebnis(String fremdKennung) async => spaet;

  @override
  dynamic noSuchMethod(Invocation i) => throw UnimplementedError('${i.memberName}');
}

ZahlungRoh _erfolg() => ZahlungRoh(
      erfolg: true,
      transaktionsCode: 'TX1',
      betragCent: 500,
      waehrung: 'EUR',
      fremdKennung: 'k1',
      androidCode: 1,
      ohneErgebnis: false,
      keinFenster: false,
      laeuftSchon: false,
      transaktion: <String?, Object?>{},
      ttpKarteGesehen: false,
    );

const _auftrag = SumupAuftrag(betragCent: 500, fremdKennung: 'k1');

Future<(KreiseckSumup, _FalschesNativ)> _gestartet() async {
  final n = _FalschesNativ();
  final s = KreiseckSumup(nativ: n, plattform: SumupPlattform.android);
  await s.starten(affiliateKey: 'key');
  n.aufrufe.clear();
  return (s, n);
}

void main() {
  test('kassieren vor starten wirft SumupNichtGestartet und ruft nichts nativ', () async {
    final n = _FalschesNativ();
    final s = KreiseckSumup(nativ: n, plattform: SumupPlattform.android);
    await expectLater(s.kassieren(_auftrag), throwsA(isA<SumupNichtGestartet>()));
    expect(n.aufrufe, isEmpty);
  });

  test('kassieren mit betragCent 0 gibt Abgebrochen(auftragUngueltig) ohne nativen Aufruf', () async {
    final (s, n) = await _gestartet();
    final a = await s.kassieren(const SumupAuftrag(betragCent: 0, fremdKennung: 'k'));
    expect(a, isA<SumupAbgebrochen>());
    expect((a as SumupAbgebrochen).grund, SumupGrund.auftragUngueltig);
    expect(n.aufrufe, isEmpty);
  });

  test('zweites kassieren waehrend eines laeuft gibt Abgebrochen(laeuftSchon)', () async {
    final (s, n) = await _gestartet();
    final c = Completer<ZahlungRoh>();
    n.kassierenAntwort = (_) => c.future;
    final erste = s.kassieren(_auftrag);
    final zweite = await s.kassieren(_auftrag);
    expect((zweite as SumupAbgebrochen).grund, SumupGrund.laeuftSchon);
    expect(n.aufrufe, ['kassieren']);
    c.complete(_erfolg());
    expect(await erste, isA<SumupBezahlt>());
    // Sperre ist wieder frei.
    n.kassierenAntwort = (_) async => _erfolg();
    expect(await s.kassieren(_auftrag), isA<SumupBezahlt>());
  });

  test('PlatformException beim kassieren gibt SumupUnklar', () async {
    final (s, n) = await _gestartet();
    n.kassierenAntwort = (_) => throw PlatformException(code: 'x');
    expect(await s.kassieren(_auftrag), isA<SumupUnklar>());
    n.kassierenAntwort = (_) => throw MissingPluginException();
    expect(await s.kassieren(_auftrag), isA<SumupUnklar>());
  });

  test('starten mit gleichem Key zweimal ruft nativ einmal', () async {
    final n = _FalschesNativ();
    final s = KreiseckSumup(nativ: n, plattform: SumupPlattform.android);
    expect(await s.starten(affiliateKey: 'a'), isTrue);
    expect(await s.starten(affiliateKey: 'a'), isTrue);
    expect(n.aufrufe, ['starten']);
  });

  test('anderer Key nach Start gibt false', () async {
    final n = _FalschesNativ();
    final s = KreiseckSumup(nativ: n, plattform: SumupPlattform.android);
    await s.starten(affiliateKey: 'a');
    expect(await s.starten(affiliateKey: 'b'), isFalse);
    expect(n.aufrufe, ['starten']);
  });

  test('speicher bei PlatformException gibt lesbar false', () async {
    final (s, n) = await _gestartet();
    n.speicherFehler = PlatformException(code: 'x');
    expect((await s.speicher()).lesbar, isFalse);
  });

  group('tapToPayStand iOS', () {
    // Die Felder dieser Fälle meldet nur das iOS-Plugin.
    Future<TapToPayStand> stand(TapToPayRoh r) async {
      final n = _FalschesNativ()..stand = r;
      final s = KreiseckSumup(nativ: n, plattform: SumupPlattform.ios);
      await s.starten(affiliateKey: 'key');
      return s.tapToPayStand();
    }

    test('eingebaut false', () async {
      expect(await stand(TapToPayRoh(eingebaut: false)), TapToPayStand.nichtEingebaut);
    });
    test('verfuegbar true, aktiviert false', () async {
      expect(await stand(TapToPayRoh(eingebaut: true, verfuegbar: true, aktiviert: false)),
          TapToPayStand.aktivierungNoetig);
    });
    test('103', () async {
      expect(
          await stand(TapToPayRoh(
              eingebaut: true, iosFehler: 'tapToPay', iosFehlerCode: 103)),
          TapToPayStand.geraetUngeeignet);
    });
    test('nicht angemeldet, land nicht frei, bereit', () async {
      expect(await stand(TapToPayRoh(eingebaut: true, iosFehler: 'accountNotLoggedIn')),
          TapToPayStand.nichtAngemeldet);
      expect(await stand(TapToPayRoh(eingebaut: true, verfuegbar: false)),
          TapToPayStand.landNichtFrei);
      expect(await stand(TapToPayRoh(eingebaut: true, verfuegbar: true, aktiviert: true)),
          TapToPayStand.bereit);
      expect(await stand(TapToPayRoh(eingebaut: true)), TapToPayStand.unbekannt);
    });
    test('SDK-Fehler ohne Bool-Werte ist unbekannt, 101 braucht Aktivierung', () async {
      expect(
          await stand(TapToPayRoh(eingebaut: true, iosFehler: 'code105', iosFehlerCode: 105)),
          TapToPayStand.unbekannt);
      expect(
          await stand(TapToPayRoh(eingebaut: true, iosFehler: 'fremd', iosFehlerCode: 7)),
          TapToPayStand.unbekannt);
      expect(
          await stand(TapToPayRoh(
              eingebaut: true, iosFehler: 'tapToPayActivationNeeded', iosFehlerCode: 101)),
          TapToPayStand.aktivierungNoetig);
    });
    test('PlatformException', () async {
      final (s, n) = await _gestartet();
      n.standFehler = PlatformException(code: 'x');
      expect(await s.tapToPayStand(), TapToPayStand.unbekannt);
    });
  });

  group('tapToPayStand Android', () {
    Future<TapToPayStand> stand(TapToPayRoh r) async {
      final (s, n) = await _gestartet();
      n.stand = r;
      return s.tapToPayStand();
    }

    TapToPayRoh grund(String g, [int? code]) =>
        TapToPayRoh(eingebaut: true, androidGrund: g, androidCode: code);

    test('nicht eingebaut', () async {
      expect(await stand(TapToPayRoh(eingebaut: false)), TapToPayStand.nichtEingebaut);
    });
    test('Gerät', () async {
      expect(await stand(grund('osZuAlt')), TapToPayStand.geraetUngeeignet);
      expect(await stand(grund('keinNfc')), TapToPayStand.geraetUngeeignet);
      expect(await stand(grund('nfcAus')), TapToPayStand.nfcAus);
    });
    test('Anmeldung', () async {
      expect(await stand(grund('keinToken')), TapToPayStand.nichtAngemeldet);
      expect(await stand(grund('init', 105)), TapToPayStand.nichtAngemeldet);
      expect(await stand(grund('init', 202)), TapToPayStand.nichtAngemeldet);
    });
    test('Sicherheitsprüfung 301 bis 305', () async {
      for (final c in [301, 302, 303, 304, 305]) {
        expect(await stand(grund('init', c)), TapToPayStand.sicherheitspruefung, reason: '$c');
      }
      expect(await stand(grund('init', 306)), TapToPayStand.unbekannt);
    });
    test('Land nicht frei', () async {
      expect(await stand(grund('init', 1101)), TapToPayStand.landNichtFrei);
    });
    test('unbekannt', () async {
      expect(await stand(grund('init', 999)), TapToPayStand.unbekannt);
      expect(await stand(grund('init')), TapToPayStand.unbekannt);
      expect(await stand(grund('neu')), TapToPayStand.unbekannt);
      expect(await stand(TapToPayRoh(eingebaut: true)), TapToPayStand.unbekannt);
    });
    test('bereit', () async {
      expect(await stand(TapToPayRoh(eingebaut: true, verfuegbar: true, aktiviert: true)),
          TapToPayStand.bereit);
    });
    test('iOS-Felder zählen auf Android nicht', () async {
      expect(await stand(TapToPayRoh(eingebaut: true, verfuegbar: true, aktiviert: false)),
          TapToPayStand.unbekannt);
      expect(await stand(TapToPayRoh(eingebaut: true, iosFehler: 'accountNotLoggedIn')),
          TapToPayStand.unbekannt);
    });
  });

  group('tapToPayTokenQuelle', () {
    SumupRueckruf? handler;
    late _FalschesNativ n;
    late KreiseckSumup s;

    setUp(() {
      handler = null;
      n = _FalschesNativ();
      s = KreiseckSumup(
        nativ: n,
        plattform: SumupPlattform.android,
        rueckrufSetzen: (h) => handler = h,
        tokenFrist: const Duration(milliseconds: 50),
      );
    });

    test('Token mit Ablauf', () async {
      final bis = DateTime.utc(2026, 12, 17, 12);
      await s.tapToPayTokenQuelle(
          () async => SumupToken(accessToken: 'tok-geheim', gueltigBis: bis));
      expect(n.quellen, [true]);
      final t = await handler!.tokenHolen();
      expect(t!.token, 'tok-geheim');
      expect(t.gueltigBisMs, bis.millisecondsSinceEpoch);
    });

    test('Token ohne Ablauf', () async {
      await s.tapToPayTokenQuelle(() async => const SumupToken(accessToken: 'tok-geheim'));
      final t = await handler!.tokenHolen();
      expect(t!.token, 'tok-geheim');
      expect(t.gueltigBisMs, isNull);
    });

    test('Quelle ohne Token oder mit leerem Token liefert null', () async {
      await s.tapToPayTokenQuelle(() async => null);
      expect(await handler!.tokenHolen(), isNull);
      await s.tapToPayTokenQuelle(() async => const SumupToken(accessToken: ''));
      expect(await handler!.tokenHolen(), isNull);
    });

    test('Quelle wirft liefert null', () async {
      await s.tapToPayTokenQuelle(() async => throw StateError('kein Netz'));
      expect(await handler!.tokenHolen(), isNull);
      await s.tapToPayTokenQuelle(() => throw StateError('sofort'));
      expect(await handler!.tokenHolen(), isNull);
    });

    test('Quelle haengt liefert null nach der Frist', () async {
      final nie = Completer<SumupToken?>();
      await s.tapToPayTokenQuelle(() => nie.future);
      final uhr = Stopwatch()..start();
      expect(await handler!.tokenHolen(), isNull);
      expect(uhr.elapsedMilliseconds, greaterThanOrEqualTo(45));
      expect(uhr.elapsedMilliseconds, lessThan(2000));
    });

    test('null loescht die Quelle', () async {
      await s.tapToPayTokenQuelle(() async => const SumupToken(accessToken: 'tok-geheim'));
      await s.tapToPayTokenQuelle(null);
      expect(handler, isNull);
      expect(n.quellen, [true, false]);
    });

    test('wirft nie, auch wenn nativ wirft', () async {
      n.quelleFehler = PlatformException(code: 'x');
      await s.tapToPayTokenQuelle(() async => const SumupToken(accessToken: 'tok-geheim'));
      await s.tapToPayTokenQuelle(null);
      n.quelleFehler = MissingPluginException();
      await s.tapToPayTokenQuelle(() async => null);
    });

    test('Token steht nie im Text', () {
      expect(const SumupToken(accessToken: 'tok-geheim').toString(), isNot(contains('tok-geheim')));
    });
  });

  test('spaetesErgebnis stuft wie kassieren ein', () async {
    final (s, n) = await _gestartet();
    expect(await s.spaetesErgebnis(_auftrag), isNull);
    n.spaet = _erfolg();
    expect(await s.spaetesErgebnis(_auftrag), isA<SumupBezahlt>());
  });
}
