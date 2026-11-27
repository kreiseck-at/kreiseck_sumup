package com.kreiseck.sumup

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ZahlungAuslesenTest {
  private fun tx(status: String, betrag: Double? = 12.5, einfach: Map<String, Any?> = emptyMap()) =
    TxFelder("TX1", betrag, "EUR", status, "MC1", "K1", einfach)

  @Test
  fun `SUCCESSFUL mit Code 1 gibt erfolg true`() {
    val roh = zahlungAuslesen(1, "TX1", tx("SUCCESSFUL"))
    assertEquals(true, roh.erfolg)
    assertEquals(1250L, roh.betragCent)
    assertEquals("TX1", roh.transaktionsCode)
    assertEquals("K1", roh.fremdKennung)
    assertFalse(roh.ohneErgebnis)
  }

  @Test
  fun `Code 2 ohne tx gibt erfolg false androidCode 2`() {
    val roh = zahlungAuslesen(2, null, null)
    assertEquals(false, roh.erfolg)
    assertEquals(2L, roh.androidCode)
    assertNull(roh.betragCent)
  }

  @Test
  fun `Code 15 bleibt 15`() {
    assertEquals(15L, zahlungAuslesen(15, null, null).androidCode)
  }

  @Test
  fun `resultCode null gibt ohneErgebnis`() {
    val roh = zahlungAuslesen(null, null, null)
    assertTrue(roh.ohneErgebnis)
    assertNull(roh.androidCode)
  }

  @Test
  fun `centAusEuro rechnet exakt`() {
    assertEquals(1250L, centAusEuro(12.5))
    assertEquals(30L, centAusEuro(0.1 + 0.2))
    assertNull(centAusEuro(12.345))
    assertNull(centAusEuro(null))
  }

  @Test
  fun `verschachtelter Wert in einfach landet nicht in transaktion`() {
    val roh = zahlungAuslesen(
      1, "TX1",
      tx("SUCCESSFUL", einfach = mapOf("amount" to 12.5, "cardType" to mapOf("a" to 1), "fremd" to "x", "currency" to "EUR")),
    )
    assertEquals(mapOf<String?, Any?>("amount" to 12.5, "currency" to "EUR"), roh.transaktion)
  }
}
