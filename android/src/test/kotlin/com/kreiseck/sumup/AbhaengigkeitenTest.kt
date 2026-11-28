package com.kreiseck.sumup

import org.junit.Assert.fail
import org.junit.Test

/**
 * Klassen, die das SumUp-SDK zur Laufzeit erwartet, aber nicht selbst mitbringt.
 * Fehlt eine, stürzt die App erst am Gerät ab (z. B. das Anmeldefenster, sobald
 * die Standortfreigabe erteilt ist) – nie beim Bauen.
 */
class AbhaengigkeitenTest {

  @Test
  fun `Standortdienst von Google Play ist mitgeliefert`() {
    try {
      Class.forName("com.google.android.gms.location.LocationServices")
    } catch (fehler: ClassNotFoundException) {
      fail("play-services-location fehlt: das SumUp-Anmeldefenster stürzt mit Standortfreigabe ab")
    }
  }
}
