package com.kreiseck.sumup

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SumupRandabstandTest {
  @Test
  fun `betrifft SumUp-Fenster ab Android 15`() {
    assertTrue(SumupRandabstand.betrifft("com.sumup.x", 35))
    assertFalse(SumupRandabstand.betrifft("com.sumup.x", 34))
    assertFalse(SumupRandabstand.betrifft("com.kreiseck.x", 35))
  }
}
