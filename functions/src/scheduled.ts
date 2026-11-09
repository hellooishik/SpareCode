import {Timestamp} from "firebase-admin/firestore";
import {onSchedule} from "firebase-functions/v2/scheduler";
import {
  ListingStatus, MAX_PAYOUT_ATTEMPTS, Order, OrderStatus, PayoutStatus, RAZORPAY_KEY_SECRET, db, listings, orders,
} from "./common";
import {payoutToSeller, releaseOrder} from "./payouts";

export const releaseExpiredReservations = onSchedule("every 10 minutes", async () => {
  const stale = await listings
    .where("status", "==", ListingStatus.RESERVED)
    .where("reservedUntil", "<", Timestamp.now())
    .get();
  for (const doc of stale.docs) {
    await db.runTransaction(async (tx) => {
      const [listing, order] = await Promise.all([tx.get(doc.ref), tx.get(orders.doc(doc.id))]);
      const data = listing.data();
      if (order.exists || data?.status !== ListingStatus.RESERVED || data.reservedUntil.toMillis() > Date.now()) return;
      tx.update(doc.ref, {status: ListingStatus.ACTIVE, reservedBy: null, reservedUntil: null, razorpayOrderId: null});
    });
  }
});

// Ends the 48h hold on orders nobody confirmed or disputed, and pays the seller.
export const settleHeldOrders = onSchedule({schedule: "every 60 minutes", secrets: [RAZORPAY_KEY_SECRET]}, async () => {
  const due = await orders
    .where("status", "==", OrderStatus.HELD)
    .where("releaseAt", "<", Timestamp.now())
    .get();
  for (const doc of due.docs) {
    await releaseOrder(doc.id, (order: Order) => {
      if (order.status !== OrderStatus.HELD) throw new Error("no longer held");
    }).catch(() => undefined);
  }
  // Sellers can add a UPI ID from the app at any time; pay whatever was waiting on one.
  const waiting = await orders.where("payoutStatus", "==", PayoutStatus.AWAITING_UPI).get();
  for (const doc of waiting.docs) await payoutToSeller(doc.id).catch(() => undefined);
  // Retry failed payouts a few times; after that they need a look by hand.
  const failed = await orders.where("payoutStatus", "==", PayoutStatus.FAILED).get();
  for (const doc of failed.docs) {
    if (((doc.data() as Order).payoutAttempts ?? 0) >= MAX_PAYOUT_ATTEMPTS) continue;
    await payoutToSeller(doc.id).catch(() => undefined);
  }
});
