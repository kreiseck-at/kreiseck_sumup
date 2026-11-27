package com.kreiseck.sumup

/** Anfragecodes der Activity-Fenster. */
object Anfrage {
  const val ANMELDEN = 0x5301
  const val LESER = 0x5302
  const val KASSIEREN = 0x5303
}

/**
 * Offene Antworten je Vorgang. Prozessweit: überlebt eine neue Flutter-Engine,
 * damit ein Ergebnis, das nach dem Engine-Wechsel eintrifft, nicht verloren geht.
 * Jeder Vorgang wird genau einmal beantwortet.
 */
object Vorgaenge {
  private class Offen(var antwort: (Any?) -> Unit, val fremdKennung: String?, val eigner: Any?)

  private val offen = HashMap<Int, Offen>()
  private val spaete = HashMap<String, ZahlungRoh>()

  /** `false`, wenn für [anfrage] schon ein Vorgang offen ist. */
  fun oeffnen(anfrage: Int, fremdKennung: String? = null, eigner: Any? = null, antwort: (Any?) -> Unit): Boolean =
    synchronized(this) {
      if (offen.containsKey(anfrage)) return false
      offen[anfrage] = Offen(antwort, fremdKennung, eigner)
      true
    }

  /** Beantwortet genau einmal; `false`, wenn nichts offen war. */
  fun beantworten(anfrage: Int, wert: Any?, eigner: Any? = null): Boolean {
    val vorgang = synchronized(this) {
      val aktuell = offen[anfrage] ?: return@synchronized null
      // Mit Eigner nur dessen eigene Vorgänge beantworten.
      if (eigner != null && aktuell.eigner !== eigner) return@synchronized null
      offen.remove(anfrage)
    } ?: return false
    vorgang.antwort(wert)
    return true
  }

  fun istOffen(anfrage: Int): Boolean = synchronized(this) { offen.containsKey(anfrage) }

  fun merkeSpaet(fremdKennung: String, roh: ZahlungRoh) {
    synchronized(this) { spaete[fremdKennung] = roh }
  }

  /** Entnimmt das späte Ergebnis; ein zweiter Aufruf liefert `null`. */
  fun spaet(fremdKennung: String): ZahlungRoh? = synchronized(this) { spaete.remove(fremdKennung) }

  /**
   * Die Engine von [eigner] ist weg: deren offene Antworten gehen ins Leere. Eine offene Zahlung
   * wird beim Eintreffen des Ergebnisses als „spät“ gemerkt, alles andere verworfen.
   */
  fun verwaisen(eigner: Any?) {
    synchronized(this) {
      for (vorgang in offen.values) {
        if (vorgang.eigner !== eigner) continue
        val kennung = vorgang.fremdKennung
        vorgang.antwort = { wert ->
          if (kennung != null && wert is ZahlungRoh) merkeSpaet(kennung, wert)
        }
      }
    }
  }

  internal fun zuruecksetzen() {
    synchronized(this) {
      offen.clear()
      spaete.clear()
    }
  }
}
