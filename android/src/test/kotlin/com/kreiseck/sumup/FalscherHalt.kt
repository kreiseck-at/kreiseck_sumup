package com.kreiseck.sumup

/** Merkt sich, wann der Prozess gehalten und wieder freigegeben wurde. */
internal class FalscherHalt : ProzessHalt {
  val ereignisse = mutableListOf<String>()

  override fun an() {
    synchronized(ereignisse) { ereignisse += "an" }
  }

  override fun aus() {
    synchronized(ereignisse) { ereignisse += "aus" }
  }

  fun stand(): List<String> = synchronized(ereignisse) { ereignisse.toList() }

  fun leeren() {
    synchronized(ereignisse) { ereignisse.clear() }
  }
}
