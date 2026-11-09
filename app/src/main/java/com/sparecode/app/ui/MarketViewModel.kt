package com.sparecode.app.ui

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.google.firebase.functions.FirebaseFunctionsException
import com.sparecode.app.data.AuthRepository
import com.sparecode.app.data.AiSearchResult
import com.sparecode.app.data.CheckoutSession
import com.sparecode.app.data.Listing
import com.sparecode.app.data.MarketRepository
import com.sparecode.app.data.PartnerForm
import com.sparecode.app.data.CouponCheckResult
import com.sparecode.app.data.CouponDraft
import com.sparecode.app.payments.PaymentResult
import com.sparecode.app.payments.PaymentResults
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.Date

val UpiPattern = Regex("^[a-z0-9.\\-_]{2,256}@[a-z]{2,64}$")

@OptIn(ExperimentalCoroutinesApi::class)
class MarketViewModel(
    private val auth: AuthRepository = AuthRepository(),
    private val market: MarketRepository = MarketRepository(),
) : ViewModel() {

    private val uid = auth.userFlow.map { it?.uid }.distinctUntilChanged()

    val currentUid: String? get() = auth.user?.uid
    val displayName: String get() = auth.user?.displayName.orEmpty()
    val email: String get() = auth.user?.email.orEmpty()

    /** Null until the first snapshot arrives, so screens can show a loading state. */
    val listings = forUser<List<Listing>?>(null) { market.activeListings() }
    val brands = forUser(emptyList()) { market.brands() }
    val myListings = forUser(emptyList(), market::listingsBySeller)
    val purchases = forUser(emptyList(), market::purchases)
    val sales = forUser(emptyList(), market::sales)
    val profile = forUser(null, market::profile)
    val applications = forUser(emptyList(), market::applications)

    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = _busy.asStateFlow()

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    private val _checkout = Channel<CheckoutSession>(Channel.BUFFERED)
    /** The UI opens Razorpay for each session; results come back through [PaymentResults]. */
    val checkoutRequests: Flow<CheckoutSession> = _checkout.receiveAsFlow()

    private val _purchased = Channel<String>(Channel.BUFFERED)
    val purchased: Flow<String> = _purchased.receiveAsFlow()

    init {
        // Collect any coupons friends gifted to this email before the user joined.
        viewModelScope.launch {
            uid.collect { id ->
                if (id != null) runCatching { market.claimGifts() }.onSuccess { n ->
                    if (n > 0) _message.value = "You received $n gifted coupon${if (n == 1) "" else "s"}!"
                }
            }
        }
        viewModelScope.launch {
            PaymentResults.events.collect { result ->
                when (result) {
                    // Never skipped while busy: the buyer has already paid. The webhook is the backup.
                    is PaymentResult.Success -> action("Payment successful. Your code is ready", force = true) {
                        val orderId = market.confirmPayment(result.orderId, result.paymentId, result.signature)
                        _purchased.send(orderId)
                    }
                    is PaymentResult.Failure -> _message.value = result.message
                }
            }
        }
    }

    fun listing(id: String) = market.listing(id).catch { emit(null) }
    fun order(id: String) = market.order(id).catch { emit(null) }
    fun brandListings(brandId: String) = market.brandListings(brandId).catch { emit(emptyList()) }

    suspend fun revealCode(listingId: String): String? =
        runCatching { market.revealCode(listingId) }.getOrNull()

    /** Validates the details the seller typed, before any network call. Returns an error or null. */
    fun validateDraft(draft: CouponDraft): String? = when {
        draft.brandId == null -> "Choose a brand"
        draft.title.isBlank() -> "Describe the offer"
        draft.code.isBlank() -> "Enter the coupon code"
        (draft.price.toLongOrNull() ?: 0) <= 0 -> "Enter a valid price"
        draft.expiresAt?.after(Date()) != true -> "Pick a future expiry date"
        else -> null
    }

    /** Runs the server checker. Errors come back as a failed result rather than throwing. */
    suspend fun checkCoupon(draft: CouponDraft): Result<CouponCheckResult> = runCatching {
        market.checkCoupon(draft.brandId!!, draft.code.trim(), draft.expiresAt!!)
    }

    fun submitListing(draft: CouponDraft, proof: Uri, onDone: () -> Unit) = action(null, onDone) {
        val uid = auth.user?.uid ?: error("Please sign in again")
        validateDraft(draft)?.let { error(it) }
        val proofPath = market.uploadProof(uid, proof)
        val verified = market.createListing(
            draft.brandId!!, draft.title.trim(), draft.description.trim(), draft.category,
            draft.code.trim(), draft.price.toLong(), draft.expiresAt!!, proofPath,
        )
        _message.value = if (verified) "Listed and verified with the brand" else "Your coupon is live"
    }

    fun removeListing(id: String, onDone: () -> Unit) =
        action("Listing removed", onDone) { market.removeListing(id) }

    fun buy(listingId: String) = action(null) {
        _checkout.send(market.startCheckout(listingId))
    }

    fun confirmOrder(id: String) =
        action("Thanks! Payment released to the seller") { market.confirmOrder(id) }

    fun disputeOrder(id: String, reason: String) =
        action("Reported. Your payment stays on hold while we review") {
            require(reason.trim().length >= 5) { "Tell us a bit more about what went wrong" }
            market.disputeOrder(id, reason.trim())
        }

    fun registerUpi(upiId: String, brandId: String?, onDone: () -> Unit) = action(null, onDone) {
        val id = upiId.trim().lowercase()
        require(UpiPattern.matches(id)) { "Enter a valid UPI ID, like name@okaxis" }
        val status = market.registerPayoutUpi(auth.user?.uid ?: error("Please sign in again"), id, brandId)
        _message.value = if (status == "active") "UPI ID verified. You'll be paid here" else "UPI ID saved. You'll be paid here"
    }

    fun applyBrandPartner(form: PartnerForm, onDone: () -> Unit) =
        action("Application sent. We'll be in touch", onDone) {
            require(form.brandName.isNotBlank() && form.contactName.isNotBlank()) { "Fill in brand and contact name" }
            require(android.util.Patterns.EMAIL_ADDRESS.matcher(form.contactEmail).matches()) { "Enter a valid email" }
            require(form.website.length <= 200 && form.message.length <= 1000) { "Please shorten your website or message" }
            market.applyBrandPartner(auth.user?.uid ?: error("Please sign in again"), form)
        }

    /** Asks SpareCode AI; if it can't be reached, matches locally so search always works. */
    suspend fun aiSearch(query: String): AiSearchResult =
        runCatching { market.aiSearch(query) }.getOrElse { localSearch(query, listings.value.orEmpty()) }

    fun giftOrder(orderId: String, email: String, message: String, onDone: () -> Unit) = action(null, onDone) {
        val to = email.trim().lowercase()
        require(android.util.Patterns.EMAIL_ADDRESS.matcher(to).matches()) { "Enter a valid email" }
        require(to != this.email.lowercase()) { "You can't gift a coupon to yourself" }
        val status = market.giftOrder(orderId, to, message.trim())
        _message.value = if (status == "pending") "Gift saved. $to gets it as soon as they join SpareCode" else "Gift sent to $to"
    }

    fun updateAvatar(image: Uri) = action("Profile photo updated") {
        market.updateAvatar(auth.user?.uid ?: error("Please sign in again"), image)
    }

    fun updateProfile(name: String, phone: String, onDone: () -> Unit) = action("Profile updated", onDone) {
        val n = name.trim()
        val p = phone.filter { it.isDigit() || it == '+' }
        require(n.isNotEmpty()) { "Enter your name" }
        require(n.length <= 100) { "Name is too long" }
        require(p.isEmpty() || p.length in 10..15) { "Enter a valid phone number" }
        auth.updateDisplayName(n)
        market.updateProfile(auth.user?.uid ?: error("Please sign in again"), n, p)
    }

    fun deleteAccount(onDone: () -> Unit) = action("Your account has been deleted", onDone) {
        market.deleteAccount()
    }

    fun showMessage(text: String) {
        _message.value = text
    }

    fun messageShown() {
        _message.value = null
    }

    private fun <T> forUser(initial: T, source: (String) -> Flow<T>): StateFlow<T> =
        uid.flatMapLatest { id -> if (id == null) flowOf(initial) else source(id).catch { emit(initial) } }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), initial)

    private fun action(
        success: String?,
        onDone: () -> Unit = {},
        force: Boolean = false,
        block: suspend () -> Unit,
    ) {
        if (_busy.value && !force) return
        viewModelScope.launch {
            _busy.value = true
            runCatching { block() }
                .onSuccess { success?.let { _message.value = it }; onDone() }
                .onFailure { _message.value = friendly(it) }
            _busy.value = false
        }
    }

    private fun friendly(e: Throwable) = when {
        e is FirebaseFunctionsException && e.code == FirebaseFunctionsException.Code.UNAVAILABLE ->
            "You're offline. Check your connection and try again"
        // The server isn't deployed yet (e.g. payments not switched on).
        e is FirebaseFunctionsException && e.code in setOf(
            FirebaseFunctionsException.Code.NOT_FOUND, FirebaseFunctionsException.Code.UNIMPLEMENTED,
        ) -> "Payments are being set up and will be available soon"
        else -> e.message ?: "Something went wrong"
    }
}
