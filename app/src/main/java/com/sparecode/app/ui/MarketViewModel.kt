package com.sparecode.app.ui

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.functions.FirebaseFunctionsException
import com.sparecode.app.data.AuthRepository
import com.sparecode.app.data.AiSearchResult
import com.sparecode.app.data.CheckoutSession
import com.sparecode.app.data.Listing
import com.sparecode.app.data.Order
import com.sparecode.app.data.MarketRepository
import com.sparecode.app.data.PartnerForm
import com.sparecode.app.data.CouponCheckResult
import com.sparecode.app.data.CouponDraft
import com.sparecode.app.payments.PaymentResult
import com.sparecode.app.payments.PaymentResults
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.Date
import java.util.concurrent.TimeUnit

/** An order to open after payment; [pending] while the server is still confirming it. */
data class Purchase(val orderId: String, val pending: Boolean = false)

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

    val listingsState = forUserState { market.activeListings() }
    /** Null until the first snapshot arrives, so screens can show a loading state. */
    val listings = listingsState.dataOr(null)
    val brands = forUser(emptyList()) { market.brands() }
    val myListingsState = forUserState(market::listingsBySeller)
    val myListings = myListingsState.dataOr(emptyList())
    val purchasesState = forUserState(market::purchases)
    val purchases = purchasesState.dataOr(emptyList())
    val sales = forUser(emptyList(), market::sales)
    val profile = forUser(null, market::profile)
    val applications = forUser(emptyList(), market::applications)

    /** From the ID token's `admin` claim; re-read on every sign-in. */
    val isAdmin: StateFlow<Boolean> = uid.mapLatest { id -> id != null && runCatching { auth.isAdmin() }.getOrDefault(false) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, false)
    // Only collected by the admin console, so non-admins never run these queries.
    val openDisputes = forUserState { market.openDisputes() }
    val pendingApplications = forUserState { market.pendingApplications() }

    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = _busy.asStateFlow()

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    private val _checkout = Channel<CheckoutSession>(Channel.BUFFERED)
    /** The UI opens Razorpay for each session; results come back through [PaymentResults]. */
    val checkoutRequests: Flow<CheckoutSession> = _checkout.receiveAsFlow()

    private val _purchased = Channel<Purchase>(Channel.BUFFERED)
    /** Where to go after paying. Orders are keyed by listing id. */
    val purchased: Flow<Purchase> = _purchased.receiveAsFlow()

    init {
        // Collect any coupons friends gifted to this email before the user joined.
        viewModelScope.launch {
            uid.collect { id ->
                // Creates the profile if sign up was interrupted before it was saved.
                if (id != null) runCatching { auth.ensureProfile() }
                if (id != null) runCatching { market.claimGifts() }.onSuccess { n ->
                    if (n > 0) _message.value = "You received $n gifted coupon${if (n == 1) "" else "s"}!"
                }
            }
        }
        viewModelScope.launch {
            PaymentResults.events.collect { result ->
                PaymentResults.consume()
                when (result) {
                    is PaymentResult.Success -> confirmPaid(result)
                    is PaymentResult.Verifying -> paymentPending(result.listingId)
                    is PaymentResult.Failure -> _message.value = result.message
                }
            }
        }
    }

    /** Never skipped while busy: the buyer has already paid. The webhook is the backup. */
    private fun confirmPaid(result: PaymentResult.Success) {
        viewModelScope.launch {
            _busy.value = true
            var orderId: String? = null
            var finalError: Throwable? = null
            for (attempt in 0 until 3) {
                try {
                    orderId = market.confirmPayment(result.orderId, result.paymentId, result.signature)
                    break
                } catch (e: Exception) {
                    // Only network/server hiccups are worth retrying. Anything else (sold to someone
                    // else and refunded, bad signature) is a final answer the buyer needs to see.
                    if (!isTransient(e)) { finalError = e; break }
                }
                if (attempt < 2) delay(1_000L shl attempt)
            }
            _busy.value = false
            when {
                orderId != null -> {
                    _message.value = "Payment successful. Your code is ready"
                    _purchased.send(Purchase(orderId))
                }
                finalError != null -> _message.value = friendly(finalError)
                else -> paymentPending(result.listingId)
            }
        }
    }

    /** Paid, but not confirmed yet. The webhook finishes it and the order screen updates itself. */
    private suspend fun paymentPending(listingId: String?) {
        if (listingId == null) {
            _message.value = "Payment received. We're confirming it, your code will appear in My purchases shortly."
            return
        }
        _message.value = "Payment received. We're confirming it, your code will appear here shortly."
        _purchased.send(Purchase(listingId, pending = true))
    }

    fun listing(id: String): Flow<UiState<Listing>> = retryable { market.listing(id) }
    fun order(id: String): Flow<UiState<Order>> = retryable { market.order(id) }
    fun brandListings(brandId: String) = market.brandListings(brandId).catch { emit(emptyList()) }

    suspend fun revealCode(listingId: String, retry: () -> Unit): UiState<String> =
        runCatching { market.revealCode(listingId) }.fold(
            onSuccess = { if (it == null) UiState.NotFound else UiState.Data(it) },
            onFailure = { UiState.Error("Couldn't load your code", retry) },
        )

    /** Validates the details the seller typed, before any network call. Returns an error or null. */
    fun validateDraft(draft: CouponDraft): String? = validateCouponDraft(draft)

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
        _message.value = if (status == "pending") "Gift saved. We'll send it once they verify their email." else "Gift sent to $to"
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

    fun adminCreateListing(draft: CouponDraft, isTest: Boolean, onDone: () -> Unit) =
        action(if (isTest) "Test coupon listed" else "Coupon listed", onDone) {
            validateDraft(draft)?.let { error(it) }
            market.adminCreateListing(
                draft.brandId!!, draft.title.trim(), draft.code.trim(), draft.price.toLong(), draft.expiresAt!!, isTest,
            )
        }

    fun adminRemoveListing(id: String) = action("Listing removed") { market.adminRemoveListing(id) }

    fun adminPurgeTestListings() = action(null) {
        val n = market.adminPurgeTestListings()
        _message.value = if (n == 0) "No live test coupons to remove" else "Removed $n test coupon${if (n == 1) "" else "s"}"
    }

    fun resolveDispute(orderId: String, refund: Boolean) =
        action(if (refund) "Buyer refunded" else "Payment released to the seller") { market.resolveDispute(orderId, refund) }

    fun reviewBrandApplication(id: String, approve: Boolean) =
        action(if (approve) "Brand approved" else "Application rejected") { market.reviewBrandApplication(id, approve) }

    fun showMessage(text: String) {
        _message.value = text
    }

    fun messageShown() {
        _message.value = null
    }

    private fun <T> forUser(initial: T, source: (String) -> Flow<T>): StateFlow<T> =
        uid.flatMapLatest { id -> if (id == null) flowOf(initial) else source(id).catch { emit(initial) } }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), initial)

    /** Like [forUser], but reports loading and errors so screens can offer a retry. */
    private fun <T> forUserState(source: (String) -> Flow<T>): StateFlow<UiState<T>> {
        val retries = MutableStateFlow(0)
        return combine(uid, retries) { id, _ -> id }.flatMapLatest { id ->
            if (id == null) flowOf(UiState.Loading)
            else source(id).map<T, UiState<T>> { UiState.Data(it) }
                .onStart { emit(UiState.Loading) }
                .catch { emit(UiState.Error(friendly(it)) { retries.value++ }) }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), UiState.Loading)
    }

    private fun <T> StateFlow<UiState<T>>.dataOr(fallback: T): StateFlow<T> =
        map { (it as? UiState.Data)?.value ?: fallback }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), fallback)

    /** A single document. Missing, or not ours to read (rules deny reads of missing docs), is NotFound. */
    private fun <T : Any> retryable(source: () -> Flow<T?>): Flow<UiState<T>> {
        val retries = MutableStateFlow(0)
        return retries.flatMapLatest { source().asUiState { retries.value++ } }
    }

    private fun action(
        success: String?,
        onDone: () -> Unit = {},
        block: suspend () -> Unit,
    ) {
        if (_busy.value) return
        viewModelScope.launch {
            _busy.value = true
            val result = runCatching { block() }
            // Cleared before onDone so a chained action (e.g. save UPI, then list) isn't skipped as busy.
            _busy.value = false
            result
                .onSuccess { success?.let { _message.value = it }; onDone() }
                .onFailure { _message.value = friendly(it) }
        }
    }

    private fun isTransient(e: Throwable) = isTransientError(e)

    private fun friendly(e: Throwable) = friendlyMessage(e)
}

// Pure helpers below are top level so JVM unit tests can reach them (app/src/test).

/** Validates the details the seller typed, before any network call. Returns an error or null. */
fun validateCouponDraft(draft: CouponDraft, now: Long = System.currentTimeMillis()): String? = when {
    draft.brandId == null -> "Choose a brand"
    draft.title.isBlank() -> "Describe the offer"
    draft.code.isBlank() -> "Enter the coupon code"
    (draft.price.toLongOrNull() ?: 0) <= 0 -> "Enter a valid price"
    draft.expiresAt?.after(Date(now)) != true -> "Pick a future expiry date"
    // Matches the server's createListing rule.
    (draft.expiresAt?.time ?: 0) < now + TimeUnit.HOURS.toMillis(72) ->
        "Coupon must be valid for at least 3 more days"
    else -> null
}

/** One document as UI state. Missing, or not ours to read (rules deny reads of missing docs), is NotFound. */
internal fun <T : Any> Flow<T?>.asUiState(retry: () -> Unit): Flow<UiState<T>> =
    map<T?, UiState<T>> { if (it == null) UiState.NotFound else UiState.Data(it) }
        .onStart { emit(UiState.Loading) }
        .catch { e ->
            emit(
                if (e is FirebaseFirestoreException && e.code == FirebaseFirestoreException.Code.PERMISSION_DENIED) UiState.NotFound
                else UiState.Error(friendlyMessage(e), retry),
            )
        }

internal fun isTransientError(e: Throwable) = e is FirebaseFunctionsException && e.code in setOf(
    FirebaseFunctionsException.Code.UNAVAILABLE, FirebaseFunctionsException.Code.DEADLINE_EXCEEDED,
    FirebaseFunctionsException.Code.INTERNAL, FirebaseFunctionsException.Code.UNKNOWN,
) || e is java.io.IOException

internal fun friendlyMessage(e: Throwable) = when {
    e is FirebaseFunctionsException && e.code == FirebaseFunctionsException.Code.UNAVAILABLE ||
        e is FirebaseFirestoreException && e.code == FirebaseFirestoreException.Code.UNAVAILABLE ->
        "You're offline. Check your connection and try again"
    // Rate limited by the server (e.g. startCheckout, createListing).
    e is FirebaseFunctionsException && e.code == FirebaseFunctionsException.Code.RESOURCE_EXHAUSTED ->
        "Too many attempts. Please try again in a while."
    // The function itself isn't deployed yet. A deployed function's own not-found
    // ("Listing not found", "Unknown brand") carries a real message, so show that instead.
    e is FirebaseFunctionsException && (e.code == FirebaseFunctionsException.Code.UNIMPLEMENTED ||
        e.code == FirebaseFunctionsException.Code.NOT_FOUND && e.message.isNullOrBlank() || e.message == "NOT_FOUND") ->
        "Payments are being set up and will be available soon"
    else -> e.message ?: "Something went wrong"
}
