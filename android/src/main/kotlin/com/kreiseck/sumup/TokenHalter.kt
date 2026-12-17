package com.kreiseck.sumup

import android.os.Looper
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Hält den Zugriffstoken für Tap to Pay nur im Speicher. Das SDK fragt oft und auf
 * Binder-Threads, auch mitten in der Zahlung; geholt wird erst, wenn der Token bald abläuft.
 * Fehler tragen nie den Token.
 */
internal class TokenHalter(
  private val holen: suspend () -> TokenRoh?,
  private val uhr: () -> Long = System::currentTimeMillis,
  private val frist: Long = 10_000,
  private val aufHauptthread: () -> Boolean = { Looper.myLooper() == Looper.getMainLooper() },
  private val holOrt: CoroutineContext = Dispatchers.Main,
) {
  private class Eintrag(val token: String, val bis: Long)

  @Volatile
  private var eintrag: Eintrag? = null
  private val sperre = Any()

  // Ein laufender Abruf gilt für alle Fragenden; er endet spätestens nach der Frist.
  private var laufend: CompletableDeferred<TokenRoh?>? = null

  // Jedes Leeren beginnt eine neue Generation; ein Abruf aus einer alten wird verworfen.
  private var generation = 0L
  private val bereich = CoroutineScope(SupervisorJob())

  /** Für `getAccessToken` des SDK; wirft [TtpFehler]. */
  fun zugriff(): String {
    gueltig(REST_ZUGRIFF)?.let { return it }
    // Auf dem Hauptthread kann der Dart-Rückruf nicht antworten, solange hier gewartet wird.
    if (aufHauptthread()) throw TtpFehler(null)
    return runBlocking { holeNeu(REST_ZUGRIFF) } ?: throw TtpFehler(null)
  }

  /** Vor einer Zahlung: der Token soll die ganze Kartenwartezeit tragen. */
  suspend fun auffrischen(): Boolean = gueltig(REST_ZAHLUNG) != null || holeNeu(REST_ZAHLUNG) != null

  fun leeren() {
    synchronized(sperre) {
      generation++
      eintrag = null
      laufend = null
    }
  }

  private fun gueltig(rest: Long): String? {
    val e = eintrag ?: return null
    return if (e.bis - uhr() >= rest) e.token else null
  }

  private suspend fun holeNeu(rest: Long): String? {
    gueltig(rest)?.let { return it }
    val (abruf, gen) = synchronized(sperre) {
      val l = laufend?.takeIf { !it.isCompleted } ?: starteAbruf().also { laufend = it }
      l to generation
    }
    val roh = withTimeoutOrNull(frist) { abruf.await() } ?: return null
    if (roh.token.isEmpty()) return null
    synchronized(sperre) {
      if (gen != generation) return null
      eintrag = Eintrag(roh.token, roh.gueltigBisMs ?: (uhr() + OHNE_ABLAUF))
    }
    return roh.token
  }

  /** Fragt die Quelle einmal; nach der Frist gilt der Abruf als leer, auch wenn die Quelle nie antwortet. */
  private fun starteAbruf(): CompletableDeferred<TokenRoh?> {
    val abruf = CompletableDeferred<TokenRoh?>()
    val auftrag = bereich.launch(holOrt) {
      abruf.complete(
        try {
          holen()
        } catch (fehler: Throwable) {
          null
        },
      )
    }
    bereich.launch {
      delay(frist)
      if (abruf.complete(null)) auftrag.cancel()
    }
    return abruf
  }

  companion object {
    /** So viel Rest muss ein Token haben, damit `zugriff` ihn ohne Holen liefert. */
    const val REST_ZUGRIFF = 120_000L

    /** Vor einer Zahlung: Kartenwartezeit des SDK (240 s) plus [REST_ZUGRIFF]. */
    const val REST_ZAHLUNG = 360_000L

    /** Gültigkeit eines Tokens ohne Ablaufangabe, ab Abholung. */
    const val OHNE_ABLAUF = 300_000L
  }
}

/** Prozessweite Token-Quelle: die Engine, die zuletzt eine Quelle gesetzt hat, liefert. */
internal object TtpProzess {
  private var eigner: Any? = null
  private var quelle: (suspend () -> TokenRoh?)? = null

  @Synchronized
  fun setzeQuelle(von: Any, holen: suspend () -> TokenRoh?) {
    eigner = von
    quelle = holen
  }

  @Synchronized
  fun loeseQuelle(von: Any) {
    if (eigner === von) {
      eigner = null
      quelle = null
    }
  }

  private fun aktuelle(): (suspend () -> TokenRoh?)? = synchronized(this) { quelle }

  val halter = TokenHalter(holen = { aktuelle()?.invoke() })
}
