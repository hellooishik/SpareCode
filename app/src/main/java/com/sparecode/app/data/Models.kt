package com.sparecode.app.data

import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.Exclude
import com.google.firebase.firestore.PropertyName
import java.util.Date

object ListingStatus {
    const val ACTIVE = "ACTIVE"
    // Held for a buyer while they are on the payment screen.
    const val RESERVED = "RESERVED"
    const val SOLD = "SOLD"
    const val REMOVED = "REMOVED"
}

object OrderStatus {
    // Buyer's payment is held until they confirm the code works or the hold period ends.
    const val HELD = "HELD"
    const val RELEASED = "RELEASED"
    const val DISPUTED = "DISPUTED"
    /** Set by the server while a dispute is being settled. Statuses are plain strings, so unknown ones can't crash parsing. */
    const val RESOLVING = "RESOLVING"
    const val REFUNDED = "REFUNDED"
}

object PayoutStatus {
    const val HELD = "held"
    const val AWAITING_UPI = "awaiting_upi"
    const val PROCESSING = "processing"
    const val PAID = "paid"
    const val FAILED = "failed"
    const val REFUNDED = "refunded"
}

val Categories = listOf("Food", "Shopping", "Travel", "Entertainment", "Electronics", "Other")

/** Public part of a coupon listing. The code itself is only readable by the seller and buyer. */
data class Listing(
    @DocumentId val id: String = "",
    val sellerId: String = "",
    val sellerName: String = "",
    val brandId: String = "",
    val brandName: String = "",
    val brandLogoUrl: String = "",
    val brandColor: String = "",
    val official: Boolean = false,
    val verified: Boolean = false,
    /** Demo or QA coupon, badged "TEST". Named explicitly or Firestore would map the getter to "test". */
    @get:PropertyName("isTest") val isTest: Boolean = false,
    val title: String = "",
    val description: String = "",
    val category: String = "",
    val price: Long = 0,
    val expiresAt: Timestamp = Timestamp.now(),
    val status: String = ListingStatus.ACTIVE,
    val buyerId: String? = null,
    val reservedBy: String? = null,
    val reservedUntil: Timestamp? = null,
    val createdAt: Timestamp = Timestamp.now(),
) {
    @get:Exclude
    val isExpired: Boolean get() = expiresAt.toDate().before(Date())

    @get:Exclude
    val isAvailable: Boolean
        get() = !isExpired && (status == ListingStatus.ACTIVE ||
            (status == ListingStatus.RESERVED && reservedUntil?.toDate()?.before(Date()) == true))
}

/** Stored at orders/{listingId}, so each listing can be sold at most once. */
data class Order(
    @DocumentId val id: String = "",
    val listingId: String = "",
    val buyerId: String = "",
    val sellerId: String = "",
    val brandName: String = "",
    val brandLogoUrl: String = "",
    val title: String = "",
    val price: Long = 0,
    val platformFee: Long = 0,
    val sellerAmount: Long = 0,
    val status: String = OrderStatus.HELD,
    val payoutStatus: String = PayoutStatus.HELD,
    val disputeReason: String? = null,
    /** Name of the person who gifted this coupon to the current buyer, if any. */
    val giftedFrom: String? = null,
    /** Email a gift is waiting for, until that person joins SpareCode. */
    val pendingGiftTo: String? = null,
    val createdAt: Timestamp = Timestamp.now(),
    val releaseAt: Timestamp = Timestamp.now(),
)

data class Brand(
    @DocumentId val id: String = "",
    val name: String = "",
    val logoUrl: String = "",
    val color: String = "",
    val category: String = "",
    val website: String = "",
    val featured: Boolean = false,
    val verifier: String = "none",
    val adminUids: List<String> = emptyList(),
    val payout: Payout? = null,
)

/** Where a seller (or brand) gets paid. Only UPI is supported. */
data class Payout(
    val method: String = "upi",
    val upiId: String = "",
    val name: String? = null,
    val status: String = "",
) {
    @get:Exclude
    val isSet: Boolean get() = upiId.isNotBlank()
}

data class UserProfile(
    @DocumentId val id: String = "",
    val name: String = "",
    val email: String = "",
    val phone: String = "",
    val photoUrl: String = "",
    val payout: Payout? = null,
)

data class BrandApplication(
    @DocumentId val id: String = "",
    val brandName: String = "",
    val website: String = "",
    val contactName: String = "",
    val contactEmail: String = "",
    val message: String = "",
    val status: String = "PENDING",
    val createdAt: Timestamp = Timestamp.now(),
)

/** A buyer's report on an order, stored at disputes/{orderId}. Admins settle it with resolveDispute. */
data class Dispute(
    @DocumentId val id: String = "",
    val orderId: String = "",
    val reason: String = "",
    val status: String = "OPEN",
    val createdAt: Timestamp = Timestamp.now(),
)

/** What the server returns to open Razorpay Checkout for a listing. */
data class CheckoutSession(
    val listingId: String,
    val razorpayOrderId: String,
    val amountPaise: Long,
    val currency: String,
    val keyId: String,
    val title: String,
    val brandName: String,
    val buyerEmail: String,
    val buyerName: String,
)

/** One line of the coupon checker, as returned by the checkCoupon function. */
data class CouponCheck(val id: String, val label: String, val status: String, val message: String) {
    val passed get() = status == "pass"
    val failed get() = status == "fail"
}

data class CouponCheckResult(val checks: List<CouponCheck>, val verified: Boolean, val ok: Boolean)

data class PartnerForm(
    val brandName: String,
    val website: String,
    val contactName: String,
    val contactEmail: String,
    val phone: String,
    val message: String,
)

/** What the seller has typed so far in the sell flow. */
data class CouponDraft(
    val brandId: String? = null,
    val title: String = "",
    val description: String = "",
    val category: String = Categories.first(),
    val code: String = "",
    val price: String = "",
    val expiresAt: Date? = null,
)

/** A public offer SpareCode AI found on another website; we link to it but can't sell it. */
data class WebDeal(
    val title: String,
    val brand: String,
    val code: String?,
    val description: String,
    val url: String,
    val source: String,
)

data class AiSearchResult(
    val answer: String,
    val listingIds: List<String>,
    val categories: List<String> = emptyList(),
    val web: List<WebDeal> = emptyList(),
    /** True when the AI service couldn't be reached and the app matched locally. */
    val offline: Boolean = false,
)
