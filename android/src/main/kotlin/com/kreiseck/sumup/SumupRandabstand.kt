package com.kreiseck.sumup

import android.app.Activity
import android.app.Application
import android.os.Build
import android.os.Bundle
import android.view.View
import android.view.WindowInsets

/**
 * Die Fenster des SumUp-SDK (6.0.0) kennen das randlose Zeichnen nicht, das
 * Android ab 15 erzwingt (die App zielt auf Android 16, abschalten geht dort
 * nicht mehr): Knöpfe wie „Dismiss“ lagen halb unter der Navigationsleiste
 * (Gerätetest 18.11.2026, Samsung A54). Für jedes Fenster aus `com.sumup.`
 * rückt die App den Inhalt um Status-, Navigationsleiste, Aussparung und
 * Tastatur ein. Fenster der App selbst (Flutter) bleiben unberührt, ebenso
 * Geräte vor Android 15, die nichts randlos zeichnen.
 */
object SumupRandabstand : Application.ActivityLifecycleCallbacks {
    /** Fenster aus dem SumUp-SDK auf einem Gerät, das randlos erzwingt? */
    fun betrifft(klasse: String, sdk: Int = Build.VERSION.SDK_INT): Boolean =
        sdk >= 35 && klasse.startsWith("com.sumup.")

    override fun onActivityStarted(activity: Activity) {
        if (!betrifft(activity.javaClass.name)) return
        val inhalt = activity.findViewById<View>(android.R.id.content) ?: return
        inhalt.setOnApplyWindowInsetsListener { v, insets ->
            val leisten = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
            val tastatur = insets.getInsets(WindowInsets.Type.ime())
            v.setPadding(leisten.left, leisten.top, leisten.right, maxOf(leisten.bottom, tastatur.bottom))
            // Verbraucht: der Inhalt darunter rückt nicht ein zweites Mal ein.
            WindowInsets.CONSUMED
        }
        inhalt.requestApplyInsets()
    }

    override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) {}
    override fun onActivityResumed(activity: Activity) {}
    override fun onActivityPaused(activity: Activity) {}
    override fun onActivityStopped(activity: Activity) {}
    override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) {}
    override fun onActivityDestroyed(activity: Activity) {}
}
