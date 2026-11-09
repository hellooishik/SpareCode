import {logger} from "firebase-functions";
import {FieldValue, Timestamp} from "firebase-admin/firestore";
import {HttpsError, onCall, onRequest} from "firebase-functions/v2/https";
import {
  CHECKOUT_MIN_EXPIRY_MS, HOLD_MS, Listing, ListingStatus, Order, OrderStatus, PLATFORM_FEE_PERCENT, PayoutStatus,
  DELETING_STALE_MS, RAZORPAY_KEY_ID, RAZORPAY_KEY_SECRET, RAZORPAY_WEBHOOK_SECRET, RESERVATION_MS, RESOLVING_STALE_MS, db, listings, orders, rateLimit,
  requireAdmin, requireAuth, text, users,
} from "./common";
import {payoutToSeller, releaseOrder} from "./payouts";
import {RazorpayPayment, hmacHex, paise, rzp, safeEqual} from "./razorpay";

const secrets = [RAZORPAY_KEY_SECRET];
const CHECKOUTS_PER_HOUR = 20;
const MAX_ACTIVE_RESERVATIONS = 3;

function assertBuyable(listing: Listing | undefined, buyerId: string, now: number): asserts listing is Listing {
  if (!listing) throw new HttpsError("not-found", "This coupon no longer exists");
  if (listing.sellerId === buyerId) throw new HttpsError("failed-precondition", "You can't buy your own coupon");
  if (listing.expiresAt.toMillis() <= now) throw new HttpsError("failed-precondition", "This coupon has expired");
  if (listing.expiresAt.toMillis() < now + CHECKOUT_MIN_EXPIRY_MS) {
    throw new HttpsError("failed-precondition", "This coupon expires too soon to buy safely");
  }
  if (listing.status === ListingStatus.RESERVED && listing.reservedBy !== buyerId &&
    (listing.reservedUntil?.toMillis() ?? 0) > now) {
    throw new HttpsError("failed-precondition", "Someone else is checking out this coupon. Try again in a few minutes");
  }
  if (listing.status !== ListingStatus.ACTIVE && listing.status !== ListingStatus.RESERVED) {
    throw new HttpsError("failed-precondition", "This coupon is no longer available");
  }
}

function assertSellerActive(seller: FirebaseFirestore.DocumentData | undefined) {
  const since = (seller?.deletingAt as Timestamp | undefined)?.toMillis() ?? 0;
  if (seller?.deleting === true && since > Date.now() - DELETING_STALE_MS) throw new HttpsError("failed-precondition", "This coupon is no longer available");
}

export const startCheckout = onCall({secrets}, async (req) => {
  const uid = requireAuth(req);
  const listingId = text(req.data?.listingId, "listingId", 1, 128);
  await rateLimit(uid, "checkoutLimits", CHECKOUTS_PER_HOUR, "Too many checkouts. Try again in an hour");
  const ref = listings.doc(listingId);
  const listing = (await ref.get()).data() as Listing | undefined;
  const now = Date.now();
  assertBuyable(listing, uid, now);
  const user = (await users.doc(uid).get()).data();
  const checkout = (razorpayOrderId: string) => ({
    razorpayOrderId,
    amount: paise(listing.price),
    currency: "INR",
    keyId: RAZORPAY_KEY_ID.value(),
    title: listing.title,
    brandName: listing.brandName,
    buyerEmail: req.auth?.token.email ?? user?.email ?? "",
    buyerName: user?.name ?? req.auth?.token.name ?? "",
  });

  // Already holding this one: reuse the order rather than extending the hold.
  if (listing.status === ListingStatus.RESERVED && listing.reservedBy === uid && listing.razorpayOrderId &&
    (listing.reservedUntil?.toMillis() ?? 0) > now) {
    return checkout(listing.razorpayOrderId);
  }
  const held = await listings.where("reservedBy", "==", uid).where("status", "==", ListingStatus.RESERVED).get();
  const live = held.docs.filter((d) => d.id !== listingId && (d.data().reservedUntil?.toMillis() ?? 0) > now);
  if (live.length >= MAX_ACTIVE_RESERVATIONS) {
    throw new HttpsError("resource-exhausted", "Finish or wait out your other checkouts first");
  }

  const order = await rzp<{id: string; amount: number; currency: string}>("POST", "/v1/orders", {
    amount: paise(listing.price),
    currency: "INR",
    receipt: `l_${listingId}`.slice(0, 40),
    notes: {listingId, buyerId: uid},
  });
  await db.runTransaction(async (tx) => {
    const fresh = (await tx.get(ref)).data() as Listing | undefined;
    assertBuyable(fresh, uid, Date.now());
    // Read the seller in the transaction so it serialises with deleteAccount.
    assertSellerActive((await tx.get(users.doc(fresh.sellerId))).data());
    tx.update(ref, {
      status: ListingStatus.RESERVED,
      reservedBy: uid,
      reservedUntil: Timestamp.fromMillis(Date.now() + RESERVATION_MS),
      razorpayOrderId: order.id,
    });
  });
  return {...checkout(order.id), amount: order.amount, currency: order.currency};
});

async function refund(paymentId: string) {
  return rzp<{id: string}>("POST", `/v1/payments/${paymentId}/refund`, {});
}

/**
 * Turns a captured payment into a held order. Safe to call more than once for the
 * same payment (the app and the webhook both call it).
 */
export async function fulfil(listingId: string, buyerId: string, razorpayOrderId: string, paymentId: string) {
  let payment = await rzp<RazorpayPayment>("GET", `/v1/payments/${paymentId}`);
  if (payment.order_id !== razorpayOrderId) throw new HttpsError("invalid-argument", "Payment doesn't match this order");
  if (payment.status === "authorized") {
    try {
      await rzp("POST", `/v1/payments/${paymentId}/capture`, {amount: payment.amount, currency: payment.currency});
    } catch (e) {
      payment = await rzp<RazorpayPayment>("GET", `/v1/payments/${paymentId}`);
      if (payment.status !== "captured") throw e;
    }
  } else if (payment.status !== "captured") {
    throw new HttpsError("failed-precondition", "Payment was not completed");
  }

  const listingRef = listings.doc(listingId);
  const orderRef = orders.doc(listingId);
  const feePercent = PLATFORM_FEE_PERCENT.value();
  const outcome = await db.runTransaction(async (tx) => {
    const [listingSnap, orderSnap] = await Promise.all([tx.get(listingRef), tx.get(orderRef)]);
    if (orderSnap.exists) return orderSnap.data()?.paymentId === paymentId ? "exists" : "lost";
    const listing = listingSnap.data() as Listing | undefined;
    const now = Date.now();
    const sellable = listing && paise(listing.price) === payment.amount && listing.sellerId !== buyerId &&
      listing.expiresAt.toMillis() > now && (
      listing.status === ListingStatus.ACTIVE ||
        (listing.status === ListingStatus.RESERVED &&
          (listing.razorpayOrderId === razorpayOrderId || (listing.reservedUntil?.toMillis() ?? 0) <= now)));
    if (!sellable) return "lost";

    const platformFee = Math.round(listing.price * feePercent / 100);
    tx.update(listingRef, {status: ListingStatus.SOLD, buyerId, reservedBy: null, reservedUntil: null});
    const order: Order = {
      listingId,
      buyerId,
      sellerId: listing.sellerId,
      brandName: listing.brandName,
      brandLogoUrl: listing.brandLogoUrl,
      title: listing.title,
      price: listing.price,
      platformFee,
      sellerAmount: listing.price - platformFee,
      status: OrderStatus.HELD,
      paymentId,
      razorpayOrderId,
      payoutStatus: PayoutStatus.HELD,
      payoutId: null,
      disputeReason: null,
      createdAt: Timestamp.fromMillis(now),
      releaseAt: Timestamp.fromMillis(now + HOLD_MS),
    };
    tx.create(orderRef, order);
    return "created";
  });

  if (outcome === "lost") {
    await refund(paymentId).catch((e) => logger.error("Refund for lost listing failed", {paymentId, error: String(e)}));
    throw new HttpsError("failed-precondition", "Coupon was sold to someone else. You have been refunded.");
  }
  return listingId;
}

export const confirmPayment = onCall({secrets}, async (req) => {
  const uid = requireAuth(req);
  const razorpayOrderId = text(req.data?.razorpayOrderId, "razorpayOrderId", 1, 64);
  const paymentId = text(req.data?.razorpayPaymentId, "razorpayPaymentId", 1, 64);
  const signature = text(req.data?.razorpaySignature, "razorpaySignature", 1, 256);
  if (!safeEqual(hmacHex(RAZORPAY_KEY_SECRET.value(), `${razorpayOrderId}|${paymentId}`), signature)) {
    throw new HttpsError("permission-denied", "Payment signature is invalid");
  }
  const rzpOrder = await rzp<{notes?: Record<string, string>}>("GET", `/v1/orders/${razorpayOrderId}`);
  const listingId = rzpOrder.notes?.listingId;
  if (!listingId || rzpOrder.notes?.buyerId !== uid) throw new HttpsError("permission-denied", "This payment isn't yours");
  return {orderId: await fulfil(listingId, uid, razorpayOrderId, paymentId)};
});

export const razorpayWebhook = onRequest({secrets: [RAZORPAY_KEY_SECRET, RAZORPAY_WEBHOOK_SECRET]}, async (req, res) => {
  const signature = req.get("x-razorpay-signature") ?? "";
  if (req.method !== "POST" || !safeEqual(hmacHex(RAZORPAY_WEBHOOK_SECRET.value(), req.rawBody), signature)) {
    res.status(400).send("Invalid signature");
    return;
  }
  const event = req.body?.event as string | undefined;
  const payment = req.body?.payload?.payment?.entity as RazorpayPayment | undefined;
  const payout = req.body?.payload?.payout?.entity as {id: string; reference_id?: string} | undefined;
  const payoutResult = event === "payout.processed" ? PayoutStatus.PAID :
    ["payout.failed", "payout.rejected", "payout.reversed"].includes(event ?? "") ? PayoutStatus.FAILED : null;
  if (payoutResult && payout?.reference_id) {
    const ref = orders.doc(payout.reference_id);
    await db.runTransaction(async (tx) => {
      const order = (await tx.get(ref)).data() as Order | undefined;
      if (!order || (order.payoutId && order.payoutId !== payout.id)) return; // an older attempt
      // A repeat of a failure already recorded.
      if (!order.payoutId && payoutResult === PayoutStatus.FAILED && order.payoutStatus === PayoutStatus.FAILED) return;
      tx.update(ref, payoutResult === PayoutStatus.PAID ? {payoutStatus: payoutResult, payoutId: payout.id} : {
        // That attempt's idempotency key is spent; the scheduled job retries with the next one.
        payoutStatus: payoutResult, payoutId: null, payoutAttempts: (order.payoutAttempts ?? 0) + 1,
        // Lets payoutToSeller see this result if it lands before its own write.
        lastFailedPayoutId: payout.id,
      });
    });
  }
  if ((event === "payment.captured" || event === "order.paid") && payment?.order_id) {
    const rzpOrder = await rzp<{notes?: Record<string, string>}>("GET", `/v1/orders/${payment.order_id}`);
    const {listingId, buyerId} = rzpOrder.notes ?? {};
    if (listingId && buyerId) {
      try {
        await fulfil(listingId, buyerId, payment.order_id, payment.id);
      } catch (e) {
        if (!(e instanceof HttpsError)) {
          logger.error("Webhook fulfil failed", {paymentId: payment.id, error: String(e)});
          res.status(500).send("Retry");
          return;
        }
      }
    }
  }
  res.status(200).send("ok");
});

function assertChangeable(order: Order, uid: string) {
  if (order.buyerId !== uid) throw new HttpsError("not-found", "Order not found");
  if (order.status !== OrderStatus.HELD || order.releaseAt.toMillis() <= Date.now()) {
    throw new HttpsError("failed-precondition", "This order can no longer be changed");
  }
}

export const confirmOrder = onCall({secrets}, async (req) => {
  const uid = requireAuth(req);
  const orderId = text(req.data?.orderId, "orderId", 1, 128);
  await releaseOrder(orderId, (order) => assertChangeable(order, uid));
  return {};
});

export const disputeOrder = onCall(async (req) => {
  const uid = requireAuth(req);
  const orderId = text(req.data?.orderId, "orderId", 1, 128);
  const reason = text(req.data?.reason, "Reason", 5, 500);
  const ref = orders.doc(orderId);
  const order = await db.runTransaction(async (tx) => {
    const order = (await tx.get(ref)).data() as Order | undefined;
    if (!order) throw new HttpsError("not-found", "Order not found");
    assertChangeable(order, uid);
    tx.update(ref, {status: OrderStatus.DISPUTED, disputeReason: reason});
    return order;
  });
  await db.collection("disputes").doc(orderId).set({
    orderId,
    buyerId: order.buyerId,
    sellerId: order.sellerId,
    reason,
    status: "OPEN",
    createdAt: FieldValue.serverTimestamp(),
  });
  return {};
});

export const resolveDispute = onCall({secrets}, async (req) => {
  requireAdmin(req);
  const orderId = text(req.data?.orderId, "orderId", 1, 128);
  const shouldRefund = req.data?.refund === true;
  const ref = orders.doc(orderId);
  // Claim the dispute so two admins (or a double tap) can't both move money.
  const order = await db.runTransaction(async (tx) => {
    const order = (await tx.get(ref)).data() as Order | undefined;
    if (!order) throw new HttpsError("not-found", "Order not found");
    // A claim older than RESOLVING_STALE_MS means the last attempt crashed mid-way; take it over.
    const stale = order.status === OrderStatus.RESOLVING &&
      (order.resolvingAt?.toMillis() ?? 0) < Date.now() - RESOLVING_STALE_MS;
    if (order.status !== OrderStatus.DISPUTED && !stale) {
      throw new HttpsError("failed-precondition", "Order is not disputed");
    }
    // Once money has gone back to the buyer the seller can never be paid for this order.
    if (!shouldRefund && order.refundId) throw new HttpsError("failed-precondition", "Order was already refunded");
    tx.update(ref, {status: OrderStatus.RESOLVING, resolvingAt: FieldValue.serverTimestamp()});
    return order;
  });

  let refundedEarlier = false;
  try {
    // Razorpay is the source of truth: a refund whose response was lost (timeout) still counts.
    const payment = order.refundId ? null :
      await rzp<RazorpayPayment & {amount_refunded?: number}>("GET", `/v1/payments/${order.paymentId}`);
    const refundedAtRazorpay = (payment?.amount_refunded ?? 0) > 0;
    if (shouldRefund) {
      if (!order.refundId) {
        // Don't ask Razorpay to refund twice.
        const refundId = payment && (payment.amount_refunded ?? 0) >= payment.amount ?
          `already-refunded:${order.paymentId}` : (await refund(order.paymentId)).id;
        await ref.update({refundId});
      }
      await ref.update({status: OrderStatus.REFUNDED, payoutStatus: PayoutStatus.REFUNDED});
    } else if (refundedAtRazorpay) {
      // The buyer already has money back, so the seller can't be paid. Record the refund.
      refundedEarlier = true;
      await ref.update({
        refundId: `already-refunded:${order.paymentId}`,
        status: OrderStatus.REFUNDED, payoutStatus: PayoutStatus.REFUNDED,
      });
    } else {
      await ref.update({status: OrderStatus.RELEASED});
    }
  } catch (e) {
    // Hand it back so it can be retried.
    await ref.update({status: OrderStatus.DISPUTED})
      .catch((err) => logger.error("Couldn't reopen dispute", {orderId, error: String(err)}));
    throw e;
  }
  if (!shouldRefund && !refundedEarlier) await payoutToSeller(orderId);
  await db.collection("disputes").doc(orderId)
    .set({status: "RESOLVED", resolvedAt: FieldValue.serverTimestamp()}, {merge: true});
  if (refundedEarlier) {
    throw new HttpsError("failed-precondition", "The buyer was already refunded, so the seller can't be paid");
  }
  return {};
});
