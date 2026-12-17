package com.kreiseck.sumup

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VorgaengeTest {
  @After
  fun aufraeumen() = Vorgaenge.zuruecksetzen()

  private fun roh(kennung: String) = ZahlungRoh(
    fremdKennung = kennung, ohneErgebnis = true, keinFenster = false, laeuftSchon = false,
    transaktion = emptyMap(), ttpKarteGesehen = false,
  )

  @Test
  fun `beantworten zweimal liefert nur die erste Antwort`() {
    val erhalten = mutableListOf<Any?>()
    assertTrue(Vorgaenge.oeffnen(1) { erhalten.add(it) })
    assertTrue(Vorgaenge.beantworten(1, "eins"))
    assertFalse(Vorgaenge.beantworten(1, "zwei"))
    assertEquals(listOf<Any?>("eins"), erhalten)
  }

  @Test
  fun `oeffnen bei offener Anfrage gibt false`() {
    assertTrue(Vorgaenge.oeffnen(2) { })
    assertFalse(Vorgaenge.oeffnen(2) { })
    Vorgaenge.beantworten(2, null)
    assertTrue(Vorgaenge.oeffnen(2) { })
  }

  @Test
  fun `spaet entnimmt genau einmal`() {
    Vorgaenge.merkeSpaet("K1", roh("K1"))
    assertEquals("K1", Vorgaenge.spaet("K1")?.fremdKennung)
    assertNull(Vorgaenge.spaet("K1"))
  }

  private val alt = Any()

  @Test
  fun `verwaisen laesst eine offene Zahlung als spaet merken`() {
    val erhalten = mutableListOf<Any?>()
    assertTrue(Vorgaenge.oeffnen(3, "K2", alt) { erhalten.add(it) })
    Vorgaenge.verwaisen(alt)
    assertTrue(Vorgaenge.beantworten(3, roh("K2")))
    assertTrue(erhalten.isEmpty())
    assertEquals("K2", Vorgaenge.spaet("K2")?.fremdKennung)
  }

  @Test
  fun `verwaisen einer alten Engine laesst den Vorgang einer neuen Engine unberuehrt`() {
    val neu = Any()
    val erhalten = mutableListOf<Any?>()
    assertTrue(Vorgaenge.oeffnen(4, "K3", neu) { erhalten.add(it) })
    Vorgaenge.verwaisen(alt)
    assertTrue(Vorgaenge.beantworten(4, roh("K3")))
    assertEquals(1, erhalten.size)
    assertNull(Vorgaenge.spaet("K3"))
  }
}
