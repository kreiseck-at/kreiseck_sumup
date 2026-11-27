import 'package:pigeon/pigeon.dart';

// Schnittstelle zwischen Dart und den nativen SumUp-SDKs.
// Erzeugen: dart run pigeon --input pigeons/sumup.dart
@ConfigurePigeon(PigeonOptions(
  dartOut: 'lib/src/nativ.g.dart',
  kotlinOut: 'android/src/main/kotlin/com/kreiseck/sumup/Nativ.g.kt',
  kotlinOptions: KotlinOptions(package: 'com.kreiseck.sumup'),
  swiftOut: 'ios/Classes/Nativ.g.swift',
))
enum ZahlWeg { leser, tapToPay }

class ZahlAuftrag {
  ZahlAuftrag({
    required this.betragCent,
    required this.waehrung,
    required this.fremdKennung,
    required this.weg,
    this.titel,
  });
  int betragCent;
  String waehrung;
  String fremdKennung;
  ZahlWeg weg;
  String? titel;
}

class ZahlungRoh {
  ZahlungRoh({
    this.erfolg,
    this.transaktionsCode,
    this.betragCent,
    this.waehrung,
    this.haendler,
    this.fremdKennung,
    this.androidCode,
    this.iosFehler,
    this.iosFehlerCode,
    this.iosStatus,
    required this.ohneErgebnis,
    required this.keinFenster,
    required this.laeuftSchon,
    required this.transaktion,
  });
  // Android: TransactionInfo.status == SUCCESSFUL bzw. RESULT_CODE == 1; iOS: CheckoutResult.success
  bool? erfolg;
  String? transaktionsCode;
  // exakt aus dem SDK-Betrag, sonst null
  int? betragCent;
  String? waehrung;
  // merchantCode
  String? haendler;
  // vom SDK zurückgemeldet, falls vorhanden
  String? fremdKennung;
  // SumUpAPI.Response.RESULT_CODE
  int? androidCode;
  // Name des SumUpSDKError-Falls; 'fremd' bei anderer Domain; null ohne Fehler
  String? iosFehler;
  // NSError.code
  int? iosFehlerCode;
  // additionalInfo["status"], groß geschrieben
  String? iosStatus;
  // Fenster/Activity zu ohne jede Rückmeldung
  bool ohneErgebnis;
  // nie gestartet: keine Activity / kein freier ViewController
  bool keinFenster;
  // nie gestartet: eine andere Zahlung läuft
  bool laeuftSchon;
  // nur Text/Zahl: transactionCode, amount, currency, vatAmount, tipAmount,
  // paymentType, entryMode, installments, cardType, cardLastDigits
  Map<String?, Object?> transaktion;
}

class AnmeldungRoh {
  AnmeldungRoh({
    required this.angemeldet,
    this.androidCode,
    this.iosFehler,
    required this.keinFenster,
  });
  bool angemeldet;
  int? androidCode;
  String? iosFehler;
  bool keinFenster;
}

class HaendlerDaten {
  HaendlerDaten({required this.code, required this.waehrung});
  String code;
  String waehrung;
}

class SpeicherDaten {
  SpeicherDaten({
    required this.lesbar,
    required this.anmeldung,
    this.haendler,
    this.leser,
  });
  bool lesbar;
  bool anmeldung;
  String? haendler;
  String? leser;
}

class TapToPayRoh {
  TapToPayRoh({
    required this.eingebaut,
    this.verfuegbar,
    this.aktiviert,
    this.iosFehler,
    this.iosFehlerCode,
  });
  bool eingebaut;
  bool? verfuegbar;
  bool? aktiviert;
  String? iosFehler;
  int? iosFehlerCode;
}

@HostApi()
abstract class SumupNativ {
  bool starten(String affiliateKey);
  bool istGestartet();
  bool istAngemeldet();
  @async
  AnmeldungRoh mitTokenAnmelden(String accessToken);
  @async
  AnmeldungRoh mitFensterAnmelden();
  HaendlerDaten? haendler();
  @async
  void leserEinstellungen();
  void leserVorbereiten();
  @async
  void abmelden();
  @async
  void vergessen();
  SpeicherDaten speicher();
  @async
  TapToPayRoh tapToPayStand();
  @async
  TapToPayRoh tapToPayAktivieren();
  String? tapToPayProduktname();
  @async
  ZahlungRoh kassieren(ZahlAuftrag auftrag);
  ZahlungRoh? spaetesErgebnis(String fremdKennung);
}
