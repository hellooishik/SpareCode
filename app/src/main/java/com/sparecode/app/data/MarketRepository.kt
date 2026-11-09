package com.sparecode.app.data

import android.net.Uri
import com.google.firebase.Firebase
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.SetOptions
import com.google.firebase.firestore.firestore
import com.google.firebase.firestore.snapshots
import com.google.firebase.functions.FirebaseFunctions
import com.google.firebase.functions.functions
import com.google.firebase.storage.FirebaseStorage
import com.google.firebase.storage.storage
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import java.util.Date
import java.util.UUID

const val FunctionsRegion = "asia-south1"

/**
 * Reads come straight from Firestore. Every write that touches money, codes or listings goes
 * through a Cloud Function (see functions/), so the rules can stay read-only for clients.
 */
class MarketRepository(
    private val db: FirebaseFirestore = Firebase.firestore,
    private val functions: FirebaseFunctions = Firebase.functions(FunctionsRegion),
    private val storage: FirebaseStorage = Firebase.storage,
) {
    private val listings = db.collection("listings")
    private val orders = db.collection("orders")

    // Sorting and expiry filtering happen client-side so no composite indexes are needed.
    fun activeListings(): Flow<List<Listing>> =
        listings.whereEqualTo("status", ListingStatus.ACTIVE).toListFlow<Listing>()
            .map { list -> list.filterNot { it.isExpired }.sortedByDescending { it.createdAt } }

    fun brandListings(brandId: String): Flow<List<Listing>> =
        listings.whereEqualTo("brandId", brandId).whereEqualTo("status", ListingStatus.ACTIVE)
            .toListFlow<Listing>()
            .map { list -> list.filterNot { it.isExpired }.sortedBy { it.price } }

    fun listingsBySeller(uid: String): Flow<List<Listing>> =
        listings.whereEqualTo("sellerId", uid).toListFlow<Listing>()
            .map { list -> list.sortedByDescending { it.createdAt } }

    fun purchases(uid: String): Flow<List<Order>> =
        orders.whereEqualTo("buyerId", uid).toListFlow<Order>()
            .map { list -> list.sortedByDescending { it.createdAt } }

    fun sales(uid: String): Flow<List<Order>> =
        orders.whereEqualTo("sellerId", uid).toListFlow<Order>()

    fun brands(): Flow<List<Brand>> =
        db.collection("brands").toListFlow<Brand>().map { list -> list.sortedBy { it.name.lowercase() } }

    fun profile(uid: String): Flow<UserProfile?> =
        db.collection("users").document(uid).snapshots().map { it.toObject(UserProfile::class.java) }

    fun applications(uid: String): Flow<List<BrandApplication>> =
        db.collection("brandApplications").whereEqualTo("uid", uid).toListFlow<BrandApplication>()
            .map { list -> list.sortedByDescending { it.createdAt } }

    fun listing(id: String): Flow<Listing?> =
        listings.document(id).snapshots().map { it.toObject(Listing::class.java) }

    fun order(id: String): Flow<Order?> =
        orders.document(id).snapshots().map { it.toObject(Order::class.java) }

    suspend fun revealCode(listingId: String): String? =
        db.collection("listingSecrets").document(listingId).get().await().getString("code")

    /** Runs the server-side coupon checker without creating anything. */
    suspend fun checkCoupon(brandId: String, code: String, expiresAt: Date): CouponCheckResult {
        val r = call("checkCoupon", "brandId" to brandId, "code" to code, "expiresAt" to expiresAt.time)
        val checks = (r["checks"] as? List<*>).orEmpty().mapNotNull { it as? Map<*, *> }.map {
            CouponCheck(
                id = it["id"] as? String ?: "",
                label = it["label"] as? String ?: "",
                status = it["status"] as? String ?: "skipped",
                message = it["message"] as? String ?: "",
            )
        }
        return CouponCheckResult(checks, r["verified"] as? Boolean ?: false, r["ok"] as? Boolean ?: false)
    }

    /** Uploads the seller's proof screenshot; only they (and admins) can read it. Returns its storage path. */
    suspend fun uploadProof(uid: String, image: Uri): String {
        val path = "proofs/$uid/${UUID.randomUUID()}.jpg"
        storage.reference.child(path).putFile(image).await()
        return path
    }

    /** Returns whether the brand's API confirmed the code. */
    suspend fun createListing(
        brandId: String, title: String, description: String, category: String,
        code: String, price: Long, expiresAt: Date, proofPath: String,
    ): Boolean = call(
        "createListing",
        "brandId" to brandId, "title" to title, "description" to description, "category" to category,
        "code" to code, "price" to price, "expiresAt" to expiresAt.time,
        "proofPath" to proofPath, "declaration" to true,
    )["verified"] as? Boolean ?: false

    suspend fun removeListing(id: String) {
        call("removeListing", "listingId" to id)
    }

    suspend fun startCheckout(listingId: String): CheckoutSession {
        val r = call("startCheckout", "listingId" to listingId)
        return CheckoutSession(
            listingId = listingId,
            razorpayOrderId = r["razorpayOrderId"] as String,
            amountPaise = (r["amount"] as Number).toLong(),
            currency = r["currency"] as? String ?: "INR",
            keyId = r["keyId"] as String,
            title = r["title"] as? String ?: "",
            brandName = r["brandName"] as? String ?: "",
            buyerEmail = r["buyerEmail"] as? String ?: "",
            buyerName = r["buyerName"] as? String ?: "",
        )
    }

    /** Server verifies the Razorpay signature and opens the held order. Returns the order id. */
    suspend fun confirmPayment(orderId: String, paymentId: String, signature: String): String =
        call(
            "confirmPayment",
            "razorpayOrderId" to orderId, "razorpayPaymentId" to paymentId, "razorpaySignature" to signature,
        )["orderId"] as String

    suspend fun confirmOrder(id: String) {
        call("confirmOrder", "orderId" to id)
    }

    suspend fun disputeOrder(id: String, reason: String) {
        call("disputeOrder", "orderId" to id, "reason" to reason)
    }

    /**
     * Saves where the seller (or brand) gets paid. Only the server may write payout details, so it
     * can validate the UPI ID with Razorpay first. Returns "active" once verified, otherwise "unverified".
     */
    @Suppress("UNUSED_PARAMETER")
    suspend fun registerPayoutUpi(uid: String, upiId: String, brandId: String? = null): String =
        call("registerPayoutUpi", "upiId" to upiId, "brandId" to brandId)["status"] as? String ?: "unverified"

    /** Saves a partner application for the SpareCode team to review. */
    suspend fun applyBrandPartner(uid: String, form: PartnerForm) {
        db.collection("brandApplications").add(
            mapOf(
                "uid" to uid, "brandName" to form.brandName, "website" to form.website,
                "contactName" to form.contactName, "contactEmail" to form.contactEmail,
                "phone" to form.phone, "message" to form.message,
                "status" to "PENDING", "createdAt" to FieldValue.serverTimestamp(),
            ),
        ).await()
    }

    suspend fun aiSearch(query: String): AiSearchResult {
        val r = call("aiSearch", "query" to query)
        fun strings(key: String) = (r[key] as? List<*>).orEmpty().filterIsInstance<String>()
        return AiSearchResult(
            answer = r["answer"] as? String ?: "",
            listingIds = strings("listingIds"),
            categories = strings("categories"),
            web = (r["web"] as? List<*>).orEmpty().mapNotNull { it as? Map<*, *> }.map {
                WebDeal(
                    title = it["title"] as? String ?: "",
                    brand = it["brand"] as? String ?: "",
                    code = it["code"] as? String,
                    description = it["description"] as? String ?: "",
                    url = it["url"] as? String ?: "",
                    source = it["source"] as? String ?: "",
                )
            },
        )
    }

    /** Gives a purchased coupon to someone else by email. Returns "sent" or "pending" (they haven't joined yet). */
    suspend fun giftOrder(orderId: String, email: String, message: String): String =
        call("giftOrder", "orderId" to orderId, "recipientEmail" to email, "message" to message.ifBlank { null })["status"] as? String ?: "sent"

    /** Collects gifts sent to this user's email before they signed up. */
    suspend fun claimGifts(): Int = (call("claimGifts")["claimed"] as? Number)?.toInt() ?: 0

    /** Uploads a new profile photo and saves its URL on the profile. */
    suspend fun updateAvatar(uid: String, image: Uri): String {
        val ref = storage.reference.child("avatars/$uid.jpg")
        ref.putFile(image).await()
        val url = ref.downloadUrl.await().toString()
        db.collection("users").document(uid).set(mapOf("photoUrl" to url), SetOptions.merge()).await()
        return url
    }

    /** Saves the editable profile details. */
    suspend fun updateProfile(uid: String, name: String, phone: String) {
        db.collection("users").document(uid).set(mapOf("name" to name, "phone" to phone), SetOptions.merge()).await()
    }

    suspend fun deleteAccount() {
        call("deleteAccount")
    }

    // Admin console. Reads need the admin claim (see firestore.rules); callables check it again.

    fun openDisputes(): Flow<List<Dispute>> =
        db.collection("disputes").whereEqualTo("status", "OPEN").toListFlow<Dispute>()
            .map { list -> list.sortedBy { it.createdAt } }

    fun pendingApplications(): Flow<List<BrandApplication>> =
        db.collection("brandApplications").whereEqualTo("status", "PENDING").toListFlow<BrandApplication>()
            .map { list -> list.sortedBy { it.createdAt } }

    /** Lists a code as an official coupon sold by the brand. Returns the listing id. */
    suspend fun adminCreateListing(
        brandId: String, title: String, code: String, price: Long, expiresAt: Date, isTest: Boolean,
    ): String = call(
        "adminCreateListing",
        "brandId" to brandId, "title" to title, "code" to code, "price" to price,
        "expiresAt" to expiresAt.time, "isTest" to isTest,
    )["listingId"] as? String ?: ""

    suspend fun adminRemoveListing(id: String) {
        call("adminRemoveListing", "listingId" to id)
    }

    /** Returns how many test coupons were taken off sale. */
    suspend fun adminPurgeTestListings(): Int = (call("adminPurgeTestListings")["removed"] as? Number)?.toInt() ?: 0

    suspend fun resolveDispute(orderId: String, refund: Boolean) {
        call("resolveDispute", "orderId" to orderId, "refund" to refund)
    }

    suspend fun reviewBrandApplication(id: String, approve: Boolean) {
        call("approveBrandApplication", "applicationId" to id, "approve" to approve)
    }

    private suspend fun call(name: String, vararg args: Pair<String, Any?>): Map<*, *> =
        functions.getHttpsCallable(name).call(args.filter { it.second != null }.toMap()).await().data as? Map<*, *>
            ?: emptyMap<String, Any>()

    private inline fun <reified T : Any> Query.toListFlow(): Flow<List<T>> =
        snapshots().map { it.toObjects(T::class.java) }
}
