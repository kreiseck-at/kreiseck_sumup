package com.kreiseck.sumup

import android.content.Context
import android.content.SharedPreferences

/**
 * Der Speicher des SumUp-SDK (`kaching_user_preferences`; SDK 6.0.0 über das
 * Plugin `sumup` 0.13.1, mit dem Plugin eingefroren). Das Plugin sagt weder, ob
 * eine Anmeldung gespeichert ist, noch ob ein Leser eingerichtet ist; der
 * Speicher schon.
 *
 * Gelesen werden nur die Händlernummer der gespeicherten Anmeldung und der Name
 * des eingerichteten Lesers – nie Zugangsdaten, nie die Seriennummer. Die
 * Händlernummer (`user.lastMid`) zeigt die Anmeldung an, weil das SDK sie beim
 * Abmelden leert; den alten Anmeldeschlüssel lässt es dabei stehen (SDK 6.0.0,
 * `LogoutReaderUtils`). Ein Speicher in anderer Form (neues SDK)
 * ergibt „nichts gespeichert“, nie einen Absturz.
 */
object SumupSpeicher {
    private const val DATEI = "kaching_user_preferences"

    private fun speicher(context: Context): SharedPreferences =
        context.getSharedPreferences(DATEI, Context.MODE_PRIVATE)

    /** Wurde SumUp auf diesem Gerät schon benutzt? Das SDK legt seinen Speicher beim ersten Start an. */
    fun benutzt(context: Context): Boolean =
        try {
            speicher(context).all.isNotEmpty()
        } catch (fehler: Exception) {
            false
        }

    /**
     * Den ganzen Speicher des SDK löschen (Entkoppeln, Widerruf). SumUp meldet
     * sich mit gespeicherten Zugangsdaten selbst wieder an; ohne das landete ein
     * später gekoppelter anderer Betrieb still auf dem alten SumUp-Konto.
     */
    fun vergessen(context: Context) {
        try {
            // Nur leeren, die Datei nicht löschen: das SDK hält dieselbe Instanz,
            // ein Löschen ließe es später Altes zurückschreiben.
            speicher(context).edit().clear().commit()
        } catch (fehler: Exception) {
            // Still: das Entkoppeln geht trotzdem durch.
        }
    }

    /**
     * `anmeldung`: eine Anmeldung ist gespeichert; `haendler`: ihre Händlernummer
     * (kein Geheimnis, die App vergleicht sie mit der Bindung); `leser`: Name des
     * eingerichteten Lesers oder `null`.
     */
    fun stand(context: Context): SpeicherDaten =
        try {
            val s = speicher(context)
            val leser = if (s.getBoolean("reader.first_setup_completed", false)) {
                s.getString("reader.name", null)?.trim()?.takeIf { it.isNotEmpty() }
            } else {
                null
            }
            val haendler = s.getString("user.lastMid", null)?.trim()?.takeIf { it.isNotEmpty() }
            SpeicherDaten(lesbar = true, anmeldung = haendler != null, haendler = haendler, leser = leser)
        } catch (fehler: Exception) {
            SpeicherDaten(lesbar = false, anmeldung = false, haendler = null, leser = null)
        }
}
