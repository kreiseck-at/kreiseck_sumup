package com.kreiseck.sumup

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Höchstens ein Start des Tap-to-Pay-SDK je Prozess. Ein gescheiterter Start wird nicht
 * gemerkt; der nächste Stand versucht es neu. Das SDK-Objekt lebt ebenso je Prozess: eine neue
 * Flutter-Engine muss dasselbe, schon gestartete Objekt nutzen.
 *
 * Wer auf den Start wartet, wartet höchstens [frist]; ein hängender Start läuft im Hintergrund
 * weiter und wird von allen Wartenden geteilt, nie doppelt angestoßen.
 */
internal object TtpStart {
  /** Das SDK meldet: schon gestartet. */
  const val SCHON_GESTARTET = 107

  /** Längste Wartezeit auf den Start; danach gilt er als gescheitert, gezahlt wurde nichts. */
  const val FRIST = 60_000L

  @Volatile
  internal var frist = FRIST

  /** Pause zwischen zwei Starts, solange das SDK nach dem Beenden noch „schon gestartet“ meldet. */
  const val PAUSE = 250L

  /** So lange wird nach dem Beenden auf das Herunterfahren gewartet; danach gilt 107 wie sonst als gestartet. */
  const val NACH_BEENDEN_WARTEN = 10_000L

  @Volatile
  internal var pause = PAUSE

  @Volatile
  internal var nachBeendenWarten = NACH_BEENDEN_WARTEN

  private val bereich = CoroutineScope(SupervisorJob() + Dispatchers.IO)

  // Start und Beenden schließen sich aus. Nur unter `this` getauscht (zuruecksetzen).
  private var sperre = Mutex()
  private var laufend: Deferred<Result<Unit>>? = null

  @Volatile
  private var gestartet = false

  // Vorgemerkt, wenn das SDK unbrauchbar oder für einen anderen Händler angemeldet ist ([TtpZahlung]) oder während
  // einer Zahlung abgemeldet wurde: vor dem nächsten Start beenden.
  @Volatile
  private var neustart = false

  // Nach dem eigenen Beenden fährt das SDK erst verzögert herunter und meldet bis dahin „schon gestartet“ (107).
  // Ein Start, der das hinnähme, hielte ein SDK für gestartet, das gleich darauf aus ist: jede Zahlung scheiterte
  // dann mit 108 (Gerätetest 18.12.2026).
  @Volatile
  private var beendet = false
  private var torSpeicher: TapToPayTor? = null

  val istGestartet: Boolean get() = gestartet

  /** Das SDK-Objekt dieses Prozesses; `null`, wenn es sich nicht erzeugen lässt. */
  @Synchronized
  fun tor(erzeugen: () -> TapToPayTor?): TapToPayTor? {
    torSpeicher?.let { return it }
    return try {
      erzeugen()?.also { torSpeicher = it }
    } catch (fehler: Throwable) {
      null
    }
  }

  /** Das SDK vor der nächsten Zahlung beenden und neu starten. */
  fun neustartVormerken() {
    neustart = true
  }

  suspend fun sicherstellen(tor: TapToPayTor, halter: TokenHalter): Result<Unit> {
    if (gestartet && !neustart) return Result.success(Unit)
    val lauf = synchronized(this) {
      laufend?.takeIf { !it.isCompleted } ?: run {
        val m = sperre
        bereich.async { m.withLock { starte(tor, halter) } }
      }.also { laufend = it }
    }
    return withTimeoutOrNull(frist) { lauf.await() } ?: Result.failure(TtpFehler(null))
  }

  private suspend fun starte(tor: TapToPayTor, halter: TokenHalter): Result<Unit> {
    // Läuft noch eine Zahlung, bleibt das SDK stehen; die Vormerkung gilt weiter.
    if (gestartet && neustart && TtpZahlung.keineLaeuft()) beendeSdk(tor)
    if (gestartet) return Result.success(Unit)
    val bis = System.nanoTime() + nachBeendenWarten * 1_000_000
    while (true) {
      val ergebnis = try {
        tor.init { halter.zugriff() }
      } catch (fehler: CancellationException) {
        throw fehler
      } catch (fehler: Exception) {
        Result.failure(fehler)
      }
      val fehler = ergebnis.exceptionOrNull()
      val schon = (fehler as? TtpFehler)?.code == SCHON_GESTARTET
      if (schon && beendet && System.nanoTime() < bis) {
        delay(pause)
        continue
      }
      if (fehler == null || schon) {
        gestartet = true
        beendet = false
        return Result.success(Unit)
      }
      return Result.failure(fehler as? TtpFehler ?: TtpFehler(null))
    }
  }

  /** Nur unter der Sperre. Schon ab hier gilt das SDK als nicht gestartet: keine Zahlung fällt in das Herunterfahren. */
  private suspend fun beendeSdk(tor: TapToPayTor) {
    gestartet = false
    neustart = false
    beendet = true
    try {
      tor.beenden()
    } catch (fehler: Exception) {
      // Beenden räumt nur auf; der nächste Start versucht es ohnehin neu.
    }
  }

  /**
   * Beendet das SDK; läuft noch eine Zahlung, erst vor dem nächsten Start. Wartet höchstens [frist]. Ein hängendes
   * Beenden läuft im Hintergrund weiter und behält die Sperre, damit kein Start in das Herunterfahren fällt.
   */
  suspend fun beenden(tor: TapToPayTor) {
    val m = synchronized(this) { sperre }
    val lauf = bereich.async {
      m.withLock {
        if (gestartet) {
          if (TtpZahlung.keineLaeuft()) beendeSdk(tor) else neustartVormerken()
        }
      }
    }
    withTimeoutOrNull(frist) { lauf.await() }
  }

  @Synchronized
  internal fun zuruecksetzen() {
    gestartet = false
    neustart = false
    beendet = false
    torSpeicher = null
    laufend = null
    sperre = Mutex()
    frist = FRIST
    pause = PAUSE
    nachBeendenWarten = NACH_BEENDEN_WARTEN
  }
}
