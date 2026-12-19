package com.kreiseck.sumup

import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class TokenHalterTest {
  private var jetzt = 1_000_000L
  private val geholt = AtomicInteger(0)
  private var antwort: suspend () -> TokenRoh? = { TokenRoh("tok-geheim", null) }

  private fun halter(hauptthread: Boolean = false, frist: Long = 10_000) = TokenHalter(
    holen = { geholt.incrementAndGet(); antwort() },
    uhr = { jetzt },
    frist = frist,
    aufHauptthread = { hauptthread },
    holOrt = Dispatchers.Default,
  )

  /** zugriff läuft beim SDK auf einem Binder-Thread, nie auf dem Test-Thread. */
  private fun zugriffNebenher(h: TokenHalter): Result<String> {
    val pool = Executors.newSingleThreadExecutor()
    try {
      return pool.submit<Result<String>> { runCatching { h.zugriff() } }.get(5, TimeUnit.SECONDS)
    } finally {
      pool.shutdownNow()
    }
  }

  @Test
  fun `gueltiger Token kommt ohne neues Holen`() {
    val h = halter()
    assertTrue(runBlocking { h.auffrischen() })
    assertEquals(1, geholt.get())
    assertEquals("tok-geheim", zugriffNebenher(h).getOrThrow())
    assertEquals(1, geholt.get())
  }

  @Test
  fun `Hauptthread ohne Token wirft sofort und holt nicht`() {
    val h = halter(hauptthread = true)
    try {
      h.zugriff()
      fail("kein Fehler")
    } catch (f: TtpFehler) {
      assertNull(f.code)
    }
    assertEquals(0, geholt.get())
  }

  @Test
  fun `Hauptthread mit gueltigem Token liefert ihn`() {
    val h = halter(hauptthread = true)
    runBlocking { h.auffrischen() }
    assertEquals("tok-geheim", h.zugriff())
  }

  @Test
  fun `Holen liefert in der Frist`() {
    antwort = { delay(30); TokenRoh("tok-geheim", jetzt + 3_600_000) }
    assertEquals("tok-geheim", zugriffNebenher(halter()).getOrThrow())
    assertEquals(1, geholt.get())
  }

  @Test
  fun `Holen antwortet nie und zugriff wirft nach der Frist`() {
    antwort = { awaitCancellation() }
    val beginn = System.nanoTime()
    val r = zugriffNebenher(halter(frist = 100))
    val ms = (System.nanoTime() - beginn) / 1_000_000
    assertTrue(r.exceptionOrNull() is TtpFehler)
    assertTrue("zu früh: $ms ms", ms >= 100)
    assertTrue("zu spät: $ms ms", ms < 3_000)
  }

  @Test
  fun `null vom Holen wirft`() {
    antwort = { null }
    assertTrue(zugriffNebenher(halter()).exceptionOrNull() is TtpFehler)
  }

  @Test
  fun `Ausnahme beim Holen wirft TtpFehler`() {
    antwort = { throw IllegalStateException("Dart weg") }
    assertTrue(zugriffNebenher(halter()).exceptionOrNull() is TtpFehler)
  }

  @Test
  fun `leerer Token gilt als keiner`() {
    antwort = { TokenRoh("", null) }
    assertFalse(runBlocking { halter().auffrischen() })
  }

  @Test
  fun `Rest unter 120 s holt neu`() {
    antwort = { TokenRoh("tok-geheim", jetzt + 200_000) }
    val h = halter()
    runBlocking { h.auffrischen() }
    jetzt += 100_000 // noch 100 s
    zugriffNebenher(h).getOrThrow()
    assertEquals(2, geholt.get())
  }

  @Test
  fun `Rest ueber 120 s holt beim Zugriff nicht neu`() {
    antwort = { TokenRoh("tok-geheim", jetzt + 200_000) }
    val h = halter()
    runBlocking { h.auffrischen() }
    jetzt += 60_000 // noch 140 s
    zugriffNebenher(h).getOrThrow()
    assertEquals(1, geholt.get())
  }

  @Test
  fun `auffrischen vor der Zahlung verlangt 360 s Rest`() {
    antwort = { TokenRoh("tok-geheim", jetzt + 300_000) }
    val h = halter()
    runBlocking { h.auffrischen() }
    runBlocking { h.auffrischen() }
    assertEquals(2, geholt.get())
    antwort = { TokenRoh("tok-geheim", jetzt + 3_600_000) }
    runBlocking { h.auffrischen() }
    runBlocking { h.auffrischen() }
    assertEquals(3, geholt.get())
  }

  @Test
  fun `ohne Ablauf gilt der Token 5 min ab Abholung`() {
    val h = halter()
    runBlocking { h.auffrischen() }
    jetzt += 179_000 // 121 s Rest
    zugriffNebenher(h).getOrThrow()
    assertEquals(1, geholt.get())
    jetzt += 2_000 // 119 s Rest
    zugriffNebenher(h).getOrThrow()
    assertEquals(2, geholt.get())
  }

  @Test
  fun `leeren holt neu`() {
    val h = halter()
    runBlocking { h.auffrischen() }
    h.leeren()
    zugriffNebenher(h).getOrThrow()
    assertEquals(2, geholt.get())
  }

  @Test
  fun `Fehlertexte tragen den Token nie`() {
    antwort = { TokenRoh("tok-geheim", jetzt + 10_000) } // gleich wieder zu kurz
    val h = halter(hauptthread = true)
    runBlocking { h.auffrischen() }
    val f = runCatching { h.zugriff() }.exceptionOrNull()
    assertTrue(f is TtpFehler)
    assertFalse(f.toString().contains("tok-geheim"))
    assertFalse((f?.message ?: "").contains("tok-geheim"))
    assertFalse(f?.stackTraceToString()?.contains("tok-geheim") ?: false)
  }

  @Test
  fun `sechs gleichzeitige Zugriffe bei haengender Quelle enden alle in der Frist`() {
    antwort = { awaitCancellation() }
    val h = halter(frist = 300)
    val pool = Executors.newFixedThreadPool(6)
    val start = CountDownLatch(1)
    try {
      val beginn = System.nanoTime()
      val laeufe = (1..6).map {
        pool.submit<Long> {
          start.await()
          val r = runCatching { h.zugriff() }
          assertTrue(r.exceptionOrNull() is TtpFehler)
          (System.nanoTime() - beginn) / 1_000_000
        }
      }
      start.countDown()
      val dauern = laeufe.map { it.get(10, TimeUnit.SECONDS) }
      assertTrue("zu lang: $dauern", dauern.all { it < 1_500 })
      assertEquals(1, geholt.get())
    } finally {
      pool.shutdownNow()
    }
  }

  @Test
  fun `nach der Frist holt der naechste Zugriff neu`() {
    antwort = { awaitCancellation() }
    val h = halter(frist = 100)
    assertTrue(zugriffNebenher(h).exceptionOrNull() is TtpFehler)
    antwort = { TokenRoh("tok-neu", null) }
    assertEquals("tok-neu", zugriffNebenher(h).getOrThrow())
    assertEquals(2, geholt.get())
  }

  @Test
  fun `leeren waehrend eines laufenden Abrufs verwirft dessen Token`() {
    val tor = CompletableDeferred<Unit>()
    val gestartet = CountDownLatch(1)
    antwort = { gestartet.countDown(); tor.await(); TokenRoh("tok-alt", null) }
    val h = halter()
    val pool = Executors.newSingleThreadExecutor()
    try {
      val lauf = pool.submit<Result<String>> { runCatching { h.zugriff() } }
      assertTrue(gestartet.await(5, TimeUnit.SECONDS))
      h.leeren()
      tor.complete(Unit)
      assertTrue(lauf.get(5, TimeUnit.SECONDS).exceptionOrNull() is TtpFehler)
    } finally {
      pool.shutdownNow()
    }
    antwort = { TokenRoh("tok-neu", null) }
    assertEquals("tok-neu", zugriffNebenher(h).getOrThrow())
    assertEquals(2, geholt.get())
  }
}
