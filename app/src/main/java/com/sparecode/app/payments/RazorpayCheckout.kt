package com.sparecode.app.payments

import android.app.Activity
import android.content.Context
import com.razorpay.Checkout
import com.sparecode.app.data.CheckoutSession
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import org.json.JSONArray
import org.json.JSONObject

sealed interface PaymentResult {
    /** [listingId] is the listing being bought, when known; orders are keyed by it. */
    data class Success(val orderId: String, val paymentId: String, val signature: String, val listingId: String?) : PaymentResult
    /** Razorpay reported success without the details to confirm it; the server webhook finishes it. */
    data class Verifying(val listingId: String?) : PaymentResult
    data class Failure(val message: String) : PaymentResult
}

/**
 * Razorpay reports results to the Activity; this hands them on to whoever started the payment.
 * The last result is replayed until [consume]d, so it isn't lost if nobody is collecting yet.
 */
object PaymentResults {
    private val _events = MutableSharedFlow<PaymentResult>(replay = 1, extraBufferCapacity = 1)
    val events: SharedFlow<PaymentResult> = _events.asSharedFlow()

    fun publish(result: PaymentResult) {
        _events.tryEmit(result)
    }

    /** Call once a result is handled so a new collector doesn't handle it again. */
    @OptIn(ExperimentalCoroutinesApi::class)
    fun consume() = _events.resetReplayCache()
}

/** The checkout in progress, saved so a payment result can be matched to its listing, even after a restart. */
object PendingPayment {
    private const val Prefs = "pending_payment"

    fun save(context: Context, razorpayOrderId: String, listingId: String) {
        prefs(context).edit().putString("orderId", razorpayOrderId).putString("listingId", listingId).apply()
    }

    /** The listing for [razorpayOrderId], or for the latest checkout when Razorpay didn't say which order. */
    fun listingFor(context: Context, razorpayOrderId: String?): String? {
        val p = prefs(context)
        return p.getString("listingId", null)?.takeIf { razorpayOrderId == null || razorpayOrderId == p.getString("orderId", null) }
    }

    fun clear(context: Context) = prefs(context).edit().clear().apply()

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences(Prefs, Context.MODE_PRIVATE)
}

object RazorpayCheckout {
    fun preload(activity: Activity) = Checkout.preload(activity.applicationContext)

    fun open(activity: Activity, session: CheckoutSession, themeColor: String) {
        PendingPayment.save(activity, session.razorpayOrderId, session.listingId)
        val options = JSONObject()
            .put("name", "SpareCode")
            .put("description", "${session.brandName} · ${session.title}")
            .put("order_id", session.razorpayOrderId)
            .put("amount", session.amountPaise)
            .put("currency", session.currency)
            .put("theme", JSONObject().put("color", themeColor))
            .put("prefill", JSONObject().put("email", session.buyerEmail).put("name", session.buyerName))
            .put("retry", JSONObject().put("enabled", true).put("max_count", 3))
            .put("config", cardAndUpiOnly())
        Checkout().apply { setKeyID(session.keyId) }.open(activity, options)
    }

    /** Hides every payment method except cards and UPI. */
    private fun cardAndUpiOnly(): JSONObject {
        val hidden = JSONArray()
        listOf("netbanking", "wallet", "paylater", "emi", "cardless_emi").forEach { hidden.put(JSONObject().put("method", it)) }
        return JSONObject().put(
            "display",
            JSONObject().put("hide", hidden).put("preferences", JSONObject().put("show_default_blocks", true)),
        )
    }
}
