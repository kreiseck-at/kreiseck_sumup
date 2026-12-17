import 'nativ.g.dart';
import 'typen.dart';

const _transaktionsSchluessel = {
  'transactionCode',
  'amount',
  'currency',
  'vatAmount',
  'tipAmount',
  'paymentType',
  'entryMode',
  'installments',
  'cardType',
  'cardLastDigits',
};

const _androidGruende = <int, SumupGrund>{
  3: SumupGrund.standortFehlt,
  4: SumupGrund.auftragUngueltig,
  5: SumupGrund.nichtAngemeldet,
  6: SumupGrund.keineVerbindung,
  7: SumupGrund.keineBerechtigung,
  8: SumupGrund.nichtAngemeldet,
  10: SumupGrund.keyUngueltig,
  11: SumupGrund.schonAngemeldet,
  12: SumupGrund.nachkommastellen,
  13: SumupGrund.osZuAlt,
  14: SumupGrund.leserAus,
};

const _iosVorKarte = <String, SumupGrund>{
  'accountNotLoggedIn': SumupGrund.nichtAngemeldet,
  'invalidAccessToken': SumupGrund.nichtAngemeldet,
  'activationNeeded': SumupGrund.einrichtung,
  'accountIsLoggedIn': SumupGrund.schonAngemeldet,
  'checkoutInProgress': SumupGrund.einrichtung,
  'checkoutCurrencyCodeMismatch': SumupGrund.einrichtung,
  'invalidAmountDecimals': SumupGrund.nachkommastellen,
  'invalidProcessAs': SumupGrund.einrichtung,
  'invalidNumberOfInstallments': SumupGrund.einrichtung,
};

const _ttpGruende = <int, SumupGrund>{
  101: SumupGrund.tapToPayAktivierung,
  103: SumupGrund.geraetUngeeignet,
  104: SumupGrund.osZuAlt,
};

/// Android-Tap-to-Pay: Codes, die vor der Karte sicher heißen "nichts abgebucht".
const _androidTtpVorKarte = <int, SumupGrund>{
  102: SumupGrund.einrichtung,
  103: SumupGrund.einrichtung,
  105: SumupGrund.nichtAngemeldet,
  106: SumupGrund.einrichtung,
  108: SumupGrund.einrichtung,
  109: SumupGrund.einrichtung,
  110: SumupGrund.einrichtung,
  202: SumupGrund.nichtAngemeldet,
  301: SumupGrund.sicherheitspruefung,
  302: SumupGrund.sicherheitspruefung,
  303: SumupGrund.sicherheitspruefung,
  304: SumupGrund.sicherheitspruefung,
  305: SumupGrund.sicherheitspruefung,
  1001: SumupGrund.auftragUngueltig,
  1010: SumupGrund.auftragUngueltig,
  1101: SumupGrund.einrichtung,
  1102: SumupGrund.einrichtung,
  1103: SumupGrund.einrichtung,
};

/// Android-Tap-to-Pay: die Karte wurde abgelehnt (DeclinedOutcome).
const _androidTtpAbgelehnt = 1025;

/// Stuft die rohe SDK-Antwort ein. Nur bei einem Code aus den Tabellen gilt
/// "nichts abgebucht"; alles andere Unklare bleibt [SumupUnklar].
SumupAusgang einstufen(
  ZahlungRoh roh, {
  required SumupAuftrag auftrag,
  required SumupPlattform plattform,
}) {
  final istAndroid = plattform == SumupPlattform.android;
  final code = istAndroid ? roh.androidCode : roh.iosFehlerCode;

  if (roh.laeuftSchon) return const SumupAbgebrochen(grund: SumupGrund.laeuftSchon);
  if (roh.keinFenster) return const SumupAbgebrochen(grund: SumupGrund.keinFenster);

  SumupUnklar unklar({bool abweichend = false}) =>
      SumupUnklar(code: code, iosFehler: roh.iosFehler, betragAbweichend: abweichend);

  if (roh.fremdKennung != null && roh.fremdKennung != auftrag.fremdKennung) {
    return unklar();
  }

  final rohCode = roh.transaktionsCode;
  // Leer oder nur Leerzeichen gilt als fehlend.
  final tc = (rohCode == null || rohCode.trim().isEmpty) ? null : rohCode;

  if (istAndroid && auftrag.weg == ZahlWeg.tapToPay) return _androidTapToPay(roh, tc);

  if (roh.erfolg == true) {
    if (tc == null) return unklar();
    final betragFalsch = roh.betragCent != null && roh.betragCent != auftrag.betragCent;
    final waehrungFalsch =
        roh.waehrung != null && roh.waehrung!.toUpperCase() != auftrag.waehrung.toUpperCase();
    if (betragFalsch || waehrungFalsch) return unklar(abweichend: true);
    return SumupBezahlt(
      transaktionsCode: tc,
      betragCent: roh.betragCent,
      waehrung: roh.waehrung,
      haendler: roh.haendler,
      fremdKennung: roh.fremdKennung,
      transaktion: _bereinigt(roh.transaktion),
      code: istAndroid ? roh.androidCode : null,
    );
  }

  if (istAndroid) {
    if (roh.ohneErgebnis) return unklar();
    if (code == 2) return SumupAbgelehnt(code: code);
    final grund = code == null ? null : _androidGruende[code];
    if (grund != null) return SumupAbgebrochen(grund: grund, code: code);
    return unklar();
  }

  // iOS
  if (tc != null) {
    return switch (roh.iosStatus) {
      'FAILED' => SumupAbgelehnt(code: code, iosStatus: roh.iosStatus),
      'CANCELLED' => SumupAbgebrochen(grund: SumupGrund.vorDerKarte, code: code),
      _ => unklar(),
    };
  }
  // Nur der SumUp-Fehlerbereich: ein fremder Code (z. B. errno 101) sagt nichts.
  if (auftrag.weg == ZahlWeg.tapToPay && roh.iosFehler != null && roh.iosFehler != 'fremd') {
    final g = code == null ? null : _ttpGruende[code];
    if (g != null) return SumupAbgebrochen(grund: g, code: code);
  }
  final name = roh.iosFehler;
  if (name != null) {
    final g = _iosVorKarte[name];
    if (g != null) return SumupAbgebrochen(grund: g, code: code);
    return unklar();
  }
  if (roh.ohneErgebnis) return unklar();
  // Nur ein Ergebnis, das ausdrücklich "nicht erfolgreich" sagt, heißt nichts
  // abgebucht. Ein Rückruf ganz ohne Ergebnis und ohne Fehler ist offen.
  if (roh.erfolg != false) return unklar();
  return SumupAbgebrochen(grund: SumupGrund.vorDerKarte, code: code);
}

/// Android-Tap-to-Pay nach Ereignis. Das SDK meldet weder Betrag noch Währung
/// noch Kennung zurück, darum gibt es keine Abweichungsprüfung.
SumupAusgang _androidTapToPay(ZahlungRoh roh, String? tc) {
  final c = roh.ttpFehlerCode;
  SumupUnklar unklar() => SumupUnklar(code: c, transaktionsCode: tc, haendler: roh.haendler);
  switch (roh.ttpEreignis) {
    case 'fertig' || 'geschlossen':
      if (roh.erfolg != true || tc == null) return unklar();
      return SumupBezahlt(
        transaktionsCode: tc,
        haendler: roh.haendler,
        transaktion: _bereinigt(roh.transaktion),
      );
    case 'gescheitert' || 'ausnahme':
      if (c == _androidTtpAbgelehnt) return SumupAbgelehnt(code: c);
      final g = (roh.ttpKarteGesehen || c == null) ? null : _androidTtpVorKarte[c];
      if (g != null) return SumupAbgebrochen(grund: g, code: c);
      return unklar();
    case 'startFehler':
      // Das SDK kam nie bis zur Zahlung: nichts abgebucht.
      final g = c == null ? null : _androidTtpVorKarte[c];
      return SumupAbgebrochen(grund: g ?? SumupGrund.einrichtung, code: c);
    case 'abgebrochen':
      if (roh.ttpKarteGesehen) return unklar();
      return SumupAbgebrochen(grund: SumupGrund.vorDerKarte, code: c);
    case 'nichtEingebaut':
      return const SumupAbgebrochen(grund: SumupGrund.einrichtung);
    case 'geraetUngeeignet':
      return const SumupAbgebrochen(grund: SumupGrund.geraetUngeeignet);
    case 'nfcAus':
      return const SumupAbgebrochen(grund: SumupGrund.nfcAus);
    case 'keinToken':
      return const SumupAbgebrochen(grund: SumupGrund.nichtAngemeldet);
    default:
      return unklar();
  }
}

Map<String, Object> _bereinigt(Map<String?, Object?> quelle) {
  final aus = <String, Object>{};
  quelle.forEach((k, v) {
    if (k != null && _transaktionsSchluessel.contains(k) && (v is String || v is num)) {
      aus[k] = v!;
    }
  });
  return aus;
}

/// Grund zu einem Android-Ergebniscode, falls der Code "nichts abgebucht" sicher sagt.
SumupGrund? grundFuerAndroidCode(int? code) => code == null ? null : _androidGruende[code];

/// Grund zu einem iOS-Fehlernamen vor der Karte, sonst null.
SumupGrund? grundFuerIosFehler(String? name) => name == null ? null : _iosVorKarte[name];
