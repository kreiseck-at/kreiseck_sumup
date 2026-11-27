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
