package com.kreiseck.sumup

import android.app.Activity
import android.content.Context
import com.sumup.merchant.reader.api.SumUpAPI
import com.sumup.merchant.reader.api.SumUpLogin
import com.sumup.merchant.reader.api.SumUpPayment
import com.sumup.reader.sdk.api.SumUpState
import java.math.BigDecimal

/** Schlüssel des Ergebniscodes in den Extras jeder SumUp-Activity. */
internal const val RESULT_CODE_SCHLUESSEL: String = SumUpAPI.Response.RESULT_CODE
internal const val TX_CODE_SCHLUESSEL: String = SumUpAPI.Response.TX_CODE
internal const val TX_INFO_SCHLUESSEL: String = SumUpAPI.Response.TX_INFO

/** Die Zahlung ließ sich nicht aufbauen (z. B. unbekannte Währung): nichts ist gestartet. */
class ZahlungUngueltig(ursache: Throwable) : Exception(ursache)

/** Euro-Betrag für das SDK aus ganzen Cent; nie über Double. */
internal fun betragAusCent(cent: Long): BigDecimal = BigDecimal(cent).movePointLeft(2)

/**
 * Dünne Schicht über dem SumUp-SDK. Nur [EchtesSdkTor] fasst das SDK an; die
 * Tests setzen ein falsches Tor ein und rufen das SDK nie.
 */
interface SdkTor {
  fun init(context: Context)
  fun istAngemeldet(): Boolean
  fun anmeldenOeffnen(activity: Activity, key: String, token: String?, anfrage: Int)
  fun haendler(): HaendlerDaten?
  fun leserOeffnen(activity: Activity, anfrage: Int)
  fun vorbereiten()
  fun abmelden()
  fun kassierenOeffnen(activity: Activity, key: String, auftrag: ZahlAuftrag, anfrage: Int)
}

class EchtesSdkTor : SdkTor {
  override fun init(context: Context) {
    SumUpState.init(context)
  }

  override fun istAngemeldet(): Boolean = SumUpAPI.isLoggedIn()

  override fun anmeldenOeffnen(activity: Activity, key: String, token: String?, anfrage: Int) {
    val builder = SumUpLogin.builder(key)
    if (token != null) builder.accessToken(token)
    SumUpAPI.openLoginActivity(activity, builder.build(), anfrage)
  }

  override fun haendler(): HaendlerDaten? {
    val aktuell = SumUpAPI.getCurrentMerchant() ?: return null
    val code = aktuell.merchantCode
    if (code.isNullOrEmpty()) return null
    return HaendlerDaten(code = code, waehrung = aktuell.currency?.isoCode ?: "")
  }

  override fun leserOeffnen(activity: Activity, anfrage: Int) {
    SumUpAPI.openCardReaderPage(activity, anfrage)
  }

  override fun vorbereiten() {
    SumUpAPI.prepareForCheckout()
  }

  override fun abmelden() {
    SumUpAPI.logout()
  }

  /** Wirft [ZahlungUngueltig], wenn die Zahlung nicht aufzubauen ist, sonst jede Ausnahme des Starts. */
  override fun kassierenOeffnen(activity: Activity, key: String, auftrag: ZahlAuftrag, anfrage: Int) {
    val zahlung = try {
      val builder = SumUpPayment.builder()
        .total(betragAusCent(auftrag.betragCent))
        .currency(SumUpPayment.Currency.valueOf(auftrag.waehrung))
        .foreignTransactionId(auftrag.fremdKennung)
        .skipSuccessScreen()
      auftrag.titel?.let { builder.title(it) }
      builder.build()
    } catch (fehler: Throwable) {
      throw ZahlungUngueltig(fehler)
    }
    SumUpAPI.checkout(activity, zahlung, anfrage)
  }
}
