package com.sparecode.app.payments

import android.app.Activity
import com.razorpay.Checkout
import com.sparecode.app.data.CheckoutSession
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import org.json.JSONArray
import org.json.JSONObject

sealed interface PaymentResult {
    data class Success(val orderId: String, val paymentId: String, val signature: String) : PaymentResult
    data class Failure(val message: String) : PaymentResult
}

/** Razorpay reports results to the Activity; this hands them on to whoever started the payment. */
object PaymentResults {
    private val _events = MutableSharedFlow<PaymentResult>(extraBufferCapacity = 1)
    val events: SharedFlow<PaymentResult> = _events.asSharedFlow()

    fun publish(result: PaymentResult) {
        _events.tryEmit(result)
    }
}

object RazorpayCheckout {
    fun preload(activity: Activity) = Checkout.preload(activity.applicationContext)

    fun open(activity: Activity, session: CheckoutSession, themeColor: String) {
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
