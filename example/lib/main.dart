import 'package:flutter/material.dart';
import 'package:kreiseck_sumup/kreiseck_sumup.dart';
import 'package:shared_preferences/shared_preferences.dart';

void main() => runApp(const BeispielApp());

/// Zeile für einen Ausgang: Typ, Grund, Code und nur, was das SDK geliefert hat (Tap to Pay auf Android
/// liefert weder Code noch Betrag); nie Zugangsdaten.
String ausgangText(SumupAusgang a) {
  final teile = switch (a) {
    SumupBezahlt() => [
        'bezahlt',
        if (a.code != null) 'Code ${a.code}',
        if (a.betragCent != null) '${a.betragCent} Cent${a.waehrung == null ? '' : ' ${a.waehrung}'}',
        'Transaktion ${a.transaktionsCode}',
      ],
    SumupAbgelehnt() => [
        'abgelehnt',
        if (a.code != null) 'Code ${a.code}',
        if (a.iosStatus != null) 'iOS-Status ${a.iosStatus}',
      ],
    SumupAbgebrochen() => ['abgebrochen', 'Grund ${a.grund.name}', if (a.code != null) 'Code ${a.code}'],
    SumupUnklar() => [
        'unklar',
        if (a.code != null) 'Code ${a.code}',
        if (a.iosFehler != null) 'iOS-Fehler ${a.iosFehler}',
        if (a.betragAbweichend) 'Betrag abweichend',
      ],
  };
  return teile.join(', ');
}

class BeispielApp extends StatelessWidget {
  const BeispielApp({super.key});

  @override
  Widget build(BuildContext context) => MaterialApp(
        title: 'kreiseck_sumup',
        theme: ThemeData(colorSchemeSeed: Colors.indigo, useMaterial3: true),
        home: const Startseite(),
      );
}

/// Ein Bildschirm, mit dem jede Funktion des Pakets am Gerät geprüft wird.
class Startseite extends StatefulWidget {
  const Startseite({super.key, this.sumup, this.zugriffVorgabe = const String.fromEnvironment('SUMUP_ZUGRIFF')});

  /// Für Tests ersetzbar.
  final KreiseckSumup? sumup;

  /// Zugriffstoken, mit dem das Feld startet. Für den Live-Gerätetest per --dart-define vorbelegbar: dort sind die
  /// Entwickleroptionen aus, niemand kann den Token nach einem Neustart über das Kabel eintippen.
  final String zugriffVorgabe;

  @override
  State<Startseite> createState() => _StartseiteState();
}

class _StartseiteState extends State<Startseite> {
  late final KreiseckSumup _sumup = widget.sumup ?? KreiseckSumup();
  // Für den Gerätetest per --dart-define vorbelegbar, damit der Key nie im Repo steht.
  final _key = TextEditingController(text: const String.fromEnvironment('SUMUP_AFFILIATE_KEY'));
  // Anmeldung ohne Fenster: am iPhone lässt sich nichts über das Kabel eintippen, darum dieselbe Vorgabe.
  late final _token = TextEditingController(text: widget.zugriffVorgabe);
  // Zugriffstoken für Tap to Pay auf Android: nie gemerkt, nie ausgegeben.
  late final _zugriff = TextEditingController(text: widget.zugriffVorgabe);
  final _betrag = TextEditingController(text: '100');
  final _zeilen = <String>[];
  ZahlWeg _weg = ZahlWeg.leser;
  SumupAuftrag? _letzter;
  int _zaehler = 0;

  // Gerätespeicher der Beispiel-App: die letzte Zahlung überlebt einen Neustart, damit
  // „Spätes Ergebnis“ nach dem Beenden der App noch weiß, wonach es fragen soll. Der Key
  // bleibt nur auf dem Testgerät, damit er nach jedem Neustart nicht neu eingefügt werden muss.
  static const _merkKey = 'beispiel.key';
  static const _merkAuftrag = 'beispiel.letzterAuftrag';
  static const _merkWeg = 'beispiel.weg';

  @override
  void initState() {
    super.initState();
    _laden();
  }

  Future<void> _laden() async {
    final p = await SharedPreferences.getInstance();
    final key = p.getString(_merkKey);
    final auftrag = p.getStringList(_merkAuftrag);
    final weg = ZahlWeg.values.where((w) => w.name == p.getString(_merkWeg));
    if (!mounted) return;
    setState(() {
      if (_key.text.isEmpty && key != null) _key.text = key;
      if (weg.isNotEmpty) _weg = weg.first;
      if (auftrag != null && auftrag.length == 3) {
        final cent = int.tryParse(auftrag[0]);
        final weg = ZahlWeg.values.where((w) => w.name == auftrag[2]);
        if (cent != null && weg.isNotEmpty) {
          _letzter = SumupAuftrag(betragCent: cent, fremdKennung: auftrag[1], weg: weg.first, titel: 'Gerätetest');
        }
      }
    });
  }

  @override
  void dispose() {
    _key.dispose();
    _token.dispose();
    _zugriff.dispose();
    _betrag.dispose();
    super.dispose();
  }

  void _zeile(String text) {
    if (mounted) setState(() => _zeilen.insert(0, text));
  }

  Future<void> _lauf(String name, Future<String> Function() tu) async {
    try {
      _zeile('$name: ${await tu()}');
    } catch (e) {
      _zeile('$name: Fehler ${e.runtimeType}');
    }
  }

  String _anmeldung(SumupAnmeldung a) =>
      'angemeldet ${a.angemeldet}, Grund ${a.grund?.name}, Code ${a.code}';

  Future<void> _kassieren() async {
    final cent = int.tryParse(_betrag.text.trim());
    if (cent == null) {
      _zeile('Kassieren: Betrag ungültig');
      return;
    }
    _zaehler++;
    final auftrag = SumupAuftrag(
      betragCent: cent,
      fremdKennung: 'test-${DateTime.now().millisecondsSinceEpoch}-$_zaehler',
      weg: _weg,
      titel: 'Gerätetest',
    );
    _letzter = auftrag;
    // Vor dem Kassieren merken: stirbt die App mitten in der Zahlung, kennt der Neustart die Kennung.
    await (await SharedPreferences.getInstance())
        .setStringList(_merkAuftrag, ['${auftrag.betragCent}', auftrag.fremdKennung, auftrag.weg.name]);
    await _lauf('Kassieren', () async => ausgangText(await _sumup.kassieren(auftrag)));
  }

  Widget _knopf(String text, Future<void> Function() tu, {Key? key}) =>
      FilledButton.tonal(key: key, onPressed: tu, child: Text(text));

  @override
  Widget build(BuildContext context) {
    return Scaffold(
      appBar: AppBar(title: const Text('kreiseck_sumup')),
      body: SafeArea(
        child: ListView(
          padding: const EdgeInsets.all(16),
          children: [
            TextField(
              controller: _key,
              obscureText: true,
              decoration: const InputDecoration(labelText: 'Affiliate Key'),
            ),
            const SizedBox(height: 8),
            Wrap(spacing: 8, runSpacing: 8, children: [
              _knopf('Starten', () => _lauf('Starten', () async {
                    final ok = await _sumup.starten(affiliateKey: _key.text.trim());
                    if (ok) await (await SharedPreferences.getInstance()).setString(_merkKey, _key.text.trim());
                    return ok ? 'gestartet' : 'nicht gestartet';
                  })),
              _knopf('Mit Fenster anmelden', () => _lauf('Anmelden (Fenster)', () async => _anmeldung(await _sumup.mitFensterAnmelden()))),
            ]),
            const SizedBox(height: 8),
            TextField(
              controller: _token,
              obscureText: true,
              decoration: const InputDecoration(labelText: 'Token'),
            ),
            const SizedBox(height: 8),
            Wrap(spacing: 8, runSpacing: 8, children: [
              _knopf('Mit Token anmelden', () => _lauf('Anmelden (Token)', () async => _anmeldung(await _sumup.mitTokenAnmelden(_token.text.trim())))),
              _knopf('Händler', () => _lauf('Händler', () async {
                    final h = await _sumup.haendler();
                    return h == null ? 'keiner' : '${h.code} ${h.waehrung}';
                  })),
              _knopf('Leser einrichten', () => _lauf('Leser einrichten', () async {
                    await _sumup.leserEinstellungen();
                    return 'zurück';
                  })),
            ]),
            const SizedBox(height: 8),
            TextField(
              controller: _zugriff,
              obscureText: true,
              decoration: const InputDecoration(labelText: 'Zugriffstoken'),
            ),
            const SizedBox(height: 8),
            Wrap(spacing: 8, runSpacing: 8, children: [
              _knopf('Token setzen', () => _lauf('Token setzen', () async {
                    final token = _zugriff.text.trim();
                    if (token.isEmpty) {
                      await _sumup.tapToPayTokenQuelle(null);
                      return 'Token gelöscht';
                    }
                    await _sumup.tapToPayTokenQuelle(() async => SumupToken(accessToken: token));
                    return 'Token gesetzt';
                  })),
              _knopf('Tap to Pay prüfen', () => _lauf('Tap to Pay Stand', () async => (await _sumup.tapToPayStand()).name)),
              _knopf('Tap to Pay aktivieren', () => _lauf('Tap to Pay aktivieren', () async {
                    final t = DateTime.now();
                    final s = await _sumup.tapToPayAktivieren();
                    return '${s.name} nach ${DateTime.now().difference(t).inSeconds} s';
                  })),
            ]),
            const SizedBox(height: 16),
            TextField(
              controller: _betrag,
              keyboardType: TextInputType.number,
              decoration: const InputDecoration(labelText: 'Betrag in Cent'),
            ),
            const SizedBox(height: 8),
            SegmentedButton<ZahlWeg>(
              segments: const [
                ButtonSegment(value: ZahlWeg.leser, label: Text('Leser')),
                ButtonSegment(value: ZahlWeg.tapToPay, label: Text('Tap to Pay')),
              ],
              selected: {_weg},
              onSelectionChanged: (s) async {
                setState(() => _weg = s.first);
                await (await SharedPreferences.getInstance()).setString(_merkWeg, s.first.name);
              },
            ),
            const SizedBox(height: 8),
            Wrap(spacing: 8, runSpacing: 8, children: [
              FilledButton(onPressed: _kassieren, child: const Text('Kassieren')),
              _knopf('Spätes Ergebnis', () => _lauf('Spätes Ergebnis', () async {
                    final a = _letzter;
                    if (a == null) return 'noch keine Zahlung';
                    final r = await _sumup.spaetesErgebnis(a);
                    return r == null ? 'nichts gemerkt' : ausgangText(r);
                  })),
              _knopf('Speicher', () => _lauf('Speicher', () async {
                    final s = await _sumup.speicher();
                    return 'lesbar ${s.lesbar}, Anmeldung ${s.anmeldung}, Händler ${s.haendler}, Leser ${s.leser}';
                  })),
              _knopf('Vergessen', () => _lauf('Vergessen', () async {
                    await _sumup.vergessen();
                    return 'erledigt';
                  })),
            ]),
            const Divider(height: 32),
            for (final z in _zeilen)
              Padding(
                padding: const EdgeInsets.symmetric(vertical: 2),
                child: SelectableText(z),
              ),
          ],
        ),
      ),
    );
  }
}
