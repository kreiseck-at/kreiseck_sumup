package com.kreiseck.sumup

import android.content.Context

/** Bau mit Tap to Pay. */
internal object TapToPayFabrik {
  const val eingebaut: Boolean = true

  @Suppress("UNUSED_PARAMETER")
  fun erzeugen(context: Context): TapToPayTor? = null
}
