package com.kreiseck.sumup

import android.os.Bundle
import com.sumup.checkout.core.models.TransactionInfo
import java.math.BigDecimal
import java.math.RoundingMode

/**
 * Rohfelder einer Transaktion. Unbewertet: ob die Zahlung gilt, entscheidet die
 * Dart-Schicht. [einfach] hält die Werte unter ihren SDK-Namen.
 */
data class TxFelder(
  val transaktionsCode: String?,
  val betrag: Double?,
  val waehrung: String?,
  val status: String?,
  val haendler: String?,
  val fremdKennung: String?,
  val einfach: Map<String, Any?>,
) {
  companion object {
    /** Die einzige Stelle, die [TransactionInfo] anfasst. */
    fun vonSdk(info: TransactionInfo): TxFelder {
      val karte = info.card
      return TxFelder(
        transaktionsCode = info.transactionCode,
        betrag = info.amount,
        waehrung = info.currency,
        status = info.status,
        haendler = info.merchantCode,
        fremdKennung = info.foreignTransactionId,
        einfach = mapOf(
          "transactionCode" to info.transactionCode,
          "amount" to info.amount,
          "currency" to info.currency,
          "vatAmount" to info.vatAmount,
          "tipAmount" to info.tipAmount,
          "paymentType" to info.paymentType,
          "entryMode" to info.entryMode,
          "installments" to info.installments,
          "cardType" to karte?.type,
          "cardLastDigits" to karte?.last4Digits,
        ),
      )
    }
  }
}

private val TRANSAKTIONS_SCHLUESSEL = listOf(
  "transactionCode", "amount", "currency", "vatAmount", "tipAmount",
  "paymentType", "entryMode", "installments", "cardType", "cardLastDigits",
)

/**
 * Euro als Cent; `null`, wenn der Betrag nicht exakt in ganzen Cent darstellbar ist.
 * Der Double-Rest (0.1 + 0.2 = 0.30000000000000004) wird vorher auf sechs
 * Nachkommastellen gerundet; echte Bruchteile von Cent bleiben `null`.
 */
fun centAusEuro(euro: Double?): Long? {
  if (euro == null || euro.isNaN() || euro.isInfinite()) return null
  val cent = BigDecimal(euro.toString()).setScale(6, RoundingMode.HALF_EVEN).movePointRight(2)
  return try {
    cent.toBigIntegerExact().toLong()
  } catch (fehler: ArithmeticException) {
    null
  }
}

/** Eine leere Antwort ohne Ergebnis, für Vorgänge, die nie gestartet sind. */
internal fun leereZahlung(
  keinFenster: Boolean = false,
  laeuftSchon: Boolean = false,
  androidCode: Long? = null,
  ohneErgebnis: Boolean = false,
  ttpEreignis: String? = null,
): ZahlungRoh = ZahlungRoh(
  androidCode = androidCode,
  ohneErgebnis = ohneErgebnis,
  keinFenster = keinFenster,
  laeuftSchon = laeuftSchon,
  transaktion = emptyMap(),
  ttpEreignis = ttpEreignis,
  ttpKarteGesehen = false,
)

/** Rohwerte aus den Extras der Zahlungs-Activity; keine Bewertung. */
fun zahlungAuslesen(resultCode: Int?, txCode: String?, tx: TxFelder?): ZahlungRoh {
  val erfolg = if (tx != null) tx.status == "SUCCESSFUL" else resultCode == 1
  val transaktion = LinkedHashMap<String?, Any?>()
  if (tx != null) {
    for (schluessel in TRANSAKTIONS_SCHLUESSEL) {
      val wert = tx.einfach[schluessel]
      if (wert is String || wert is Number) transaktion[schluessel] = wert
    }
  }
  return ZahlungRoh(
    erfolg = erfolg,
    transaktionsCode = txCode ?: tx?.transaktionsCode,
    betragCent = centAusEuro(tx?.betrag),
    waehrung = tx?.waehrung,
    haendler = tx?.haendler,
    fremdKennung = tx?.fremdKennung,
    androidCode = resultCode?.toLong(),
    ohneErgebnis = resultCode == null,
    keinFenster = false,
    laeuftSchon = false,
    transaktion = transaktion,
    ttpKarteGesehen = false,
  )
}

/** Liest das Ergebnis der Zahlungs-Activity; ohne Extras: ohne Ergebnis. */
internal fun zahlungAusExtras(extras: Bundle?): ZahlungRoh {
  if (extras == null) return zahlungAuslesen(null, null, null)
  val code = if (extras.containsKey(RESULT_CODE_SCHLUESSEL)) extras.getInt(RESULT_CODE_SCHLUESSEL) else null
  val txCode = extras.getString(TX_CODE_SCHLUESSEL)
  val tx = try {
    @Suppress("DEPRECATION")
    extras.getParcelable<TransactionInfo>(TX_INFO_SCHLUESSEL)?.let { TxFelder.vonSdk(it) }
  } catch (fehler: Exception) {
    null
  }
  return zahlungAuslesen(code, txCode, tx)
}
