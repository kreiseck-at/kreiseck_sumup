package com.kreiseck.sumup

import android.content.Context

/** Bau ohne Tap to Pay: kein SDK, kein Tor. */
internal object TapToPayFabrik {
  const val eingebaut: Boolean = false

  @Suppress("UNUSED_PARAMETER")
  fun erzeugen(context: Context): TapToPayTor? = null
}
