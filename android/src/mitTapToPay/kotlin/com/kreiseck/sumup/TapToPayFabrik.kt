package com.kreiseck.sumup

import android.content.Context
import android.os.Build

/** Mit eingebautem Tap-to-Pay-SDK; die SDK-Klassen werden erst ab Android 11 angefasst. */
internal object TapToPayFabrik {
  const val eingebaut = true

  fun erzeugen(context: Context): TapToPayTor? =
    if (Build.VERSION.SDK_INT < 30) null else EchtesTapToPayTor(context.applicationContext)
}
