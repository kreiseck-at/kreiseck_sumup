package com.kreiseck.sumup

import android.content.Context
import com.sumup.taptopay.TapToPay
import com.sumup.taptopay.TapToPayApiProvider
import com.sumup.taptopay.auth.AuthTokenProvider
import com.sumup.taptopay.exception.api.TapToPayException
import com.sumup.taptopay.payment.PaymentActivity
import com.sumup.taptopay.payment.domain.model.api.AffiliateModel
import com.sumup.taptopay.payment.domain.model.api.CheckoutData
import com.sumup.taptopay.payment.domain.model.api.PaymentEvent
import com.sumup.taptopay.payment.domain.model.api.PaymentOutput
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.mapNotNull

/** Einzige Stelle mit SumUp-Tap-to-Pay-Klassen: übersetzt deren Ereignisse und Fehler. */
internal class EchtesTapToPayTor(private val context: Context) : TapToPayTor {
  private val api: TapToPay = TapToPayApiProvider.provide(context)

  override suspend fun init(token: () -> String): Result<Unit> =
    uebersetzt(
      api.init(
        object : AuthTokenProvider {
          override fun getAccessToken(): String = token()
        },
      ),
    )

  override suspend fun altesFensterSchliessen() = ZahlFenster.schliessen(context, PaymentActivity::class.java.name)

  override fun zahlen(betragCent: Long, fremdKennung: String, key: String): Flow<TtpEreignis> {
    val daten = CheckoutData(
      betragCent,
      null,
      null,
      fremdKennung,
      null,
      null,
      null,
      null,
      AffiliateModel(key, fremdKennung),
    )
    return api.startPayment(daten, true, null)
      .mapNotNull { ereignis(it) }
      .catch { fehler -> throw if (fehler is TapToPayException) TtpFehler(fehler.code) else fehler }
  }

  override suspend fun beenden(): Result<Unit> = uebersetzt(api.tearDown())

  private fun uebersetzt(r: Result<Unit>): Result<Unit> {
    val fehler = r.exceptionOrNull() ?: return r
    return Result.failure(TtpFehler((fehler as? TapToPayException)?.code))
  }

  private fun ereignis(e: PaymentEvent): TtpEreignis? = when (e) {
    is PaymentEvent.CardPresented, is PaymentEvent.CVMRequested, is PaymentEvent.CVMPresented -> TtpEreignis.KarteGesehen
    // Erfolg ohne Ausgabe ist kein belegbarer Erfolg: unklar.
    is PaymentEvent.TransactionDone -> ausgabe(e.paymentOutput)?.let { TtpEreignis.Fertig(it) } ?: TtpEreignis.Unbekannt(null)
    is PaymentEvent.PaymentFlowClosedSuccessfully ->
      ausgabe(e.paymentOutput)?.let { TtpEreignis.Geschlossen(it) } ?: TtpEreignis.Unbekannt(null)
    is PaymentEvent.TransactionFailed ->
      TtpEreignis.Gescheitert(e.paymentOutput?.let { ausgabe(it) }, e.tapToPayException?.code)
    is PaymentEvent.TransactionCanceled -> TtpEreignis.Abgebrochen(e.paymentOutput?.let { ausgabe(it) })
    is PaymentEvent.TransactionResultUnknown -> TtpEreignis.Unbekannt(e.paymentOutput?.let { ausgabe(it) })
    // CardRequested und künftige Zwischenereignisse ändern nichts.
    else -> null
  }

  private fun ausgabe(o: PaymentOutput?): TtpAusgabe? = o?.let {
    TtpAusgabe(it.txCode, it.serverTransactionId, it.cardType, it.lastFour, it.merchantCode, it.cardScheme)
  }
}
