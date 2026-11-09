package com.sparecode.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.razorpay.PaymentData
import com.razorpay.PaymentResultWithDataListener
import com.sparecode.app.data.AppConfigRepository
import com.sparecode.app.data.LocalAppConfig
import com.sparecode.app.payments.PaymentResult
import com.sparecode.app.payments.PaymentResults
import com.sparecode.app.payments.PendingPayment
import com.sparecode.app.ui.SpareCodeApp
import com.sparecode.app.ui.theme.SpareCodeTheme
import com.sparecode.app.updates.InAppUpdater
import com.sparecode.app.updates.TesterUpdater
import com.sparecode.app.updates.UpdateState
import com.sparecode.app.updates.UpdatePrompts
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity(), PaymentResultWithDataListener {
    private lateinit var updater: InAppUpdater
    private lateinit var testerUpdater: TesterUpdater

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        AppConfigRepository.start()
        updater = InAppUpdater(this)
        testerUpdater = TesterUpdater(this)

        // Re-check whenever the app comes to the front or the required minimum version changes.
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.RESUMED) {
                AppConfigRepository.config
                    .map { it.minVersionCode > BuildConfig.VERSION_CODE }
                    .distinctUntilChanged()
                    .collect { required -> updater.check(required) }
            }
        }

        setContent {
            val config by AppConfigRepository.config.collectAsStateWithLifecycle()
            val playUpdate by updater.state.collectAsStateWithLifecycle()
            val testerUpdate by testerUpdater.state.collectAsStateWithLifecycle()
            // Play updates win; test builds fall back to App Distribution.
            val update = if (playUpdate != UpdateState.None) playUpdate else testerUpdate
            CompositionLocalProvider(LocalAppConfig provides config) {
                SpareCodeTheme {
                    SpareCodeApp()
                    UpdatePrompts(
                        state = update,
                        message = config.updateMessage,
                        onRestart = updater::completeUpdate,
                        onOpenStore = updater::openStore,
                        onInstallTester = testerUpdater::install,
                        onAllowInstalls = testerUpdater::openInstallSettings,
                        onDismiss = testerUpdater::dismiss,
                    )
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        testerUpdater.check()
    }

    override fun onDestroy() {
        updater.release()
        super.onDestroy()
    }

    // Razorpay Checkout calls these on the Activity that opened it.
    override fun onPaymentSuccess(paymentId: String?, data: PaymentData?) {
        val orderId = data?.orderId
        val signature = data?.signature
        val listingId = PendingPayment.listingFor(this, orderId)
        PendingPayment.clear(this)
        PaymentResults.publish(
            if (paymentId != null && orderId != null && signature != null) PaymentResult.Success(orderId, paymentId, signature, listingId)
            else PaymentResult.Verifying(listingId),
        )
    }

    override fun onPaymentError(code: Int, response: String?, data: PaymentData?) {
        PendingPayment.clear(this)
        PaymentResults.publish(PaymentResult.Failure("Payment was cancelled or failed. If money was deducted, it will be refunded automatically."))
    }
}
