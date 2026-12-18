import 'package:flutter/foundation.dart';

import 'einstufung.dart';
import 'nativ.g.dart';
import 'typen.dart';

/// Wird geworfen, wenn eine Methode vor [KreiseckSumup.starten] aufgerufen wird.
class SumupNichtGestartet implements Exception {
  const SumupNichtGestartet();
  @override
  String toString() => 'SumupNichtGestartet';
}

/// Stand von Tap to Pay auf diesem Gerät.
enum TapToPayStand {
  nichtEingebaut,
  geraetUngeeignet,
  nichtAngemeldet,
  landNichtFrei,
  aktivierungNoetig,
  bereit,
  unbekannt,

  /// Android: NFC ist ausgeschaltet.
  nfcAus,

  /// Android: das Gerät besteht die Sicherheitsprüfung des SDK nicht
  /// (Entwickleroptionen, USB-Debugging, debugbarer Bau). Das SDK merkt sich
  /// das Ergebnis: nach dem Ausschalten die App schließen und neu öffnen.
  sicherheitspruefung,
}

/// Ergebnis einer Anmeldung.
class SumupAnmeldung {
  const SumupAnmeldung({required this.angemeldet, this.grund, this.code});
  final bool angemeldet;
  final SumupGrund? grund;
  final int? code;
}

/// Angemeldeter Händler.
class SumupHaendler {
  const SumupHaendler({required this.code, required this.waehrung});
  final String code;
  final String waehrung;
}

/// Lesbarer Zustand des Speichers der Anmeldung.
class SumupSpeicher {
  const SumupSpeicher({
    required this.lesbar,
    required this.anmeldung,
    this.haendler,
    this.leser,
  });
  final bool lesbar;
  final bool anmeldung;
  final String? haendler;
  final String? leser;
}

/// Sichere Dart-Schicht über den nativen SumUp-SDKs.
/// Nach dem Start einer Zahlung wirft [kassieren] nie.
class KreiseckSumup {
  KreiseckSumup({
    SumupNativ? nativ,
    SumupPlattform? plattform,
    @visibleForTesting void Function(SumupRueckruf?)? rueckrufSetzen,
    @visibleForTesting Duration tokenFrist = const Duration(seconds: 10),
  })  : _nativ = nativ ?? SumupNativ(),
        _plattform = plattform ??
            (defaultTargetPlatform == TargetPlatform.iOS
                ? SumupPlattform.ios
                : SumupPlattform.android),
        _rueckrufSetzen = rueckrufSetzen ?? SumupRueckruf.setUp,
        _tokenFrist = tokenFrist;

  final SumupNativ _nativ;
  final SumupPlattform _plattform;
  final void Function(SumupRueckruf?) _rueckrufSetzen;
  final Duration _tokenFrist;
  String? _key;
  bool _laeuft = false;

  bool get _gestartet => _key != null;

  void _verlangeStart() {
    if (!_gestartet) throw const SumupNichtGestartet();
  }

  /// Startet das SDK. Gleicher Key nochmals: true ohne Aufruf; anderer Key: false.
  /// Kann eine `PlatformException` werfen.
  Future<bool> starten({required String affiliateKey}) async {
    if (_key != null) return _key == affiliateKey;
    final ok = await _nativ.starten(affiliateKey);
    if (ok) _key = affiliateKey;
    return ok;
  }

  /// Wirft nie; vor dem Start false.
  Future<bool> istAngemeldet() async {
    if (!_gestartet) return false;
    try {
      return await _nativ.istAngemeldet();
    } catch (_) {
      return false;
    }
  }

  /// Meldet mit einem Zugangstoken an. Kann eine `PlatformException` werfen.
  Future<SumupAnmeldung> mitTokenAnmelden(String accessToken) async {
    _verlangeStart();
    return _anmeldung(await _nativ.mitTokenAnmelden(accessToken));
  }

  /// Meldet über das SumUp-Fenster an. Kann eine `PlatformException` werfen.
  Future<SumupAnmeldung> mitFensterAnmelden() async {
    _verlangeStart();
    return _anmeldung(await _nativ.mitFensterAnmelden());
  }

  SumupAnmeldung _anmeldung(AnmeldungRoh roh) {
    final istAndroid = _plattform == SumupPlattform.android;
    final SumupGrund? grund = roh.keinFenster
        ? SumupGrund.keinFenster
        : (istAndroid
            ? grundFuerAndroidCode(roh.androidCode)
            : grundFuerIosFehler(roh.iosFehler));
    return SumupAnmeldung(
      angemeldet: roh.angemeldet,
      grund: roh.angemeldet ? null : grund,
      code: istAndroid ? roh.androidCode : null,
    );
  }

  /// Wirft nie; vor dem Start null.
  Future<SumupHaendler?> haendler() async {
    if (!_gestartet) return null;
    try {
      final d = await _nativ.haendler();
      return d == null ? null : SumupHaendler(code: d.code, waehrung: d.waehrung);
    } catch (_) {
      return null;
    }
  }

  Future<void> leserEinstellungen() async {
    _verlangeStart();
    await _nativ.leserEinstellungen();
  }

  Future<void> leserVorbereiten() async {
    _verlangeStart();
    await _nativ.leserVorbereiten();
  }

  Future<void> abmelden() async {
    _verlangeStart();
    await _nativ.abmelden();
  }

  /// Wirft nie, auch vor dem Start.
  Future<void> vergessen() async {
    try {
      await _nativ.vergessen();
    } catch (_) {}
  }

  /// Wirft nie; ein Fehler heißt lesbar: false.
  Future<SumupSpeicher> speicher() async {
    try {
      final d = await _nativ.speicher();
      return SumupSpeicher(
        lesbar: d.lesbar,
        anmeldung: d.anmeldung,
        haendler: d.haendler,
        leser: d.leser,
      );
    } catch (_) {
      return const SumupSpeicher(lesbar: false, anmeldung: false);
    }
  }

  /// Wirft nie; ein Fehler heißt unbekannt.
  Future<TapToPayStand> tapToPayStand() async {
    try {
      return _stand(await _nativ.tapToPayStand());
    } catch (_) {
      return TapToPayStand.unbekannt;
    }
  }

  /// Wirft nie; ein Fehler heißt unbekannt.
  Future<TapToPayStand> tapToPayAktivieren() async {
    try {
      return _stand(await _nativ.tapToPayAktivieren());
    } catch (_) {
      return TapToPayStand.unbekannt;
    }
  }

  TapToPayStand _stand(TapToPayRoh r) {
    if (!r.eingebaut) return TapToPayStand.nichtEingebaut;
    if (_plattform == SumupPlattform.android) return _androidStand(r);
    final fehlerCode = r.iosFehler == 'fremd' ? null : r.iosFehlerCode;
    if (fehlerCode == 103 || fehlerCode == 104) return TapToPayStand.geraetUngeeignet;
    if (r.iosFehler == 'accountNotLoggedIn') return TapToPayStand.nichtAngemeldet;
    if (r.verfuegbar == false && r.iosFehler == null) return TapToPayStand.landNichtFrei;
    if (r.aktiviert == false || fehlerCode == 101) return TapToPayStand.aktivierungNoetig;
    if (r.verfuegbar == true && r.aktiviert == true) return TapToPayStand.bereit;
    return TapToPayStand.unbekannt;
  }

  /// Android: Grund und Code aus dem Plugin; nur `init`-Codes aus der Tabelle sagen mehr als unbekannt.
  TapToPayStand _androidStand(TapToPayRoh r) {
    final code = r.androidCode;
    switch (r.androidGrund) {
      case 'osZuAlt' || 'keinNfc':
        return TapToPayStand.geraetUngeeignet;
      case 'nfcAus':
        return TapToPayStand.nfcAus;
      case 'keinToken':
        return TapToPayStand.nichtAngemeldet;
      case 'init':
        if (code == 105 || code == 202) return TapToPayStand.nichtAngemeldet;
        if (code != null && code >= 301 && code <= 305) return TapToPayStand.sicherheitspruefung;
        if (code == 1101) return TapToPayStand.landNichtFrei;
        return TapToPayStand.unbekannt;
      case null:
        if (r.verfuegbar == true && r.aktiviert == true) return TapToPayStand.bereit;
        return TapToPayStand.unbekannt;
      default:
        return TapToPayStand.unbekannt;
    }
  }

  /// Setzt die Quelle des Zugriffstokens für Tap to Pay auf Android; `null` löscht sie.
  /// Ohne Quelle meldet [tapToPayStand] `nichtAngemeldet`. Wirft nie.
  Future<void> tapToPayTokenQuelle(SumupTokenQuelle? quelle) async {
    _rueckrufSetzen(quelle == null ? null : _TokenRueckruf(quelle, _tokenFrist));
    try {
      await _nativ.tapToPayQuelle(quelle != null);
    } catch (_) {
      // Ohne Plugin gibt es nichts zu melden.
    }
  }

  /// Wirft nie; null bei Fehler.
  Future<String?> tapToPayProduktname() async {
    try {
      return await _nativ.tapToPayProduktname();
    } catch (_) {
      return null;
    }
  }

  /// Startet eine Kartenzahlung. Vor dem Start [SumupNichtGestartet], danach wirft sie nie.
  Future<SumupAusgang> kassieren(SumupAuftrag auftrag) async {
    _verlangeStart();
    if (auftrag.betragCent <= 0) {
      return const SumupAbgebrochen(grund: SumupGrund.auftragUngueltig);
    }
    if (_laeuft) return const SumupAbgebrochen(grund: SumupGrund.laeuftSchon);
    _laeuft = true;
    try {
      final roh = await _nativ.kassieren(ZahlAuftrag(
        betragCent: auftrag.betragCent,
        waehrung: auftrag.waehrung,
        fremdKennung: auftrag.fremdKennung,
        weg: auftrag.weg,
        titel: auftrag.titel,
      ));
      return einstufen(roh, auftrag: auftrag, plattform: _plattform);
    } catch (_) {
      // PlatformException, MissingPluginException, alles andere: ob bezahlt wurde, ist offen.
      return const SumupUnklar();
    } finally {
      _laeuft = false;
    }
  }

  /// Wirft nie; null heißt: nichts gemerkt.
  Future<SumupAusgang?> spaetesErgebnis(SumupAuftrag auftrag) async {
    try {
      final roh = await _nativ.spaetesErgebnis(auftrag.fremdKennung);
      if (roh == null) return null;
      return einstufen(roh, auftrag: auftrag, plattform: _plattform);
    } catch (_) {
      return null;
    }
  }
}

/// Beantwortet die Token-Frage des Plugins; jeder Fehler und jedes Warten über die Frist ist `null`.
class _TokenRueckruf implements SumupRueckruf {
  _TokenRueckruf(this._quelle, this._frist);

  final SumupTokenQuelle _quelle;
  final Duration _frist;

  @override
  Future<TokenRoh?> tokenHolen() async {
    try {
      final t = await _quelle().timeout(_frist);
      if (t == null || t.accessToken.isEmpty) return null;
      return TokenRoh(token: t.accessToken, gueltigBisMs: t.gueltigBis?.millisecondsSinceEpoch);
    } catch (_) {
      return null;
    }
  }
}
