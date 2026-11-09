import {createHash} from "node:crypto";
import {logger} from "firebase-functions";
import {DocumentReference, Timestamp} from "firebase-admin/firestore";
import {HttpsError, onCall} from "firebase-functions/v2/https";
import {
  Brand, Listing, Order, OrderStatus, Payout, PayoutStatus, RAZORPAYX_ACCOUNT_NUMBER, RAZORPAY_KEY_SECRET, brands, db,
  listings, matches, optionalText, orders, requireAuth, users,
} from "./common";
import {RazorpayError, paise, rzp} from "./razorpay";

const UPI_ID = /^[a-zA-Z0-9.\-_]{2,256}@[a-zA-Z]{2,64}$/;

/** The payout destination for an order: the brand's for official listings, otherwise the seller's. */
async function payeeRef(order: Order): Promise<DocumentReference> {
  const listing = (await listings.doc(order.listingId).get()).data() as Listing | undefined;
  return listing?.official ? brands.doc(listing.brandId) : users.doc(order.sellerId);
}

/**
 * Makes sure the payee has a RazorpayX contact and a fund account for their current UPI ID,
 * creating them if the UPI ID was saved straight from the app or has changed.
 */
async function ensureFundAccount(ref: DocumentReference, payout: Payout, fallbackName: string): Promise<Payout> {
  if (payout.fundAccountId && payout.fundAccountUpi === payout.upiId) return payout;
  let contactId = payout.contactId;
  if (!contactId) {
    const contact = await rzp<{id: string}>("POST", "/v1/contacts", {
      name: payout.name ?? fallbackName,
      type: "vendor",
      reference_id: createHash("sha256").update(ref.path).digest("hex").slice(0, 32),
    });
    contactId = contact.id;
  }
  const account = await rzp<{id: string}>("POST", "/v1/fund_accounts", {
    contact_id: contactId,
    account_type: "vpa",
    vpa: {address: payout.upiId},
  });
  const updated: Payout = {...payout, contactId, fundAccountId: account.id, fundAccountUpi: payout.upiId};
  await ref.set({payout: {contactId, fundAccountId: account.id, fundAccountUpi: payout.upiId}}, {merge: true});
  return updated;
}

/**
 * Sends the seller's share of a RELEASED order to their UPI ID. Leaves the order
 * "awaiting_upi" when the seller hasn't added one yet. Safe to call more than once.
 */
export async function payoutToSeller(orderId: string) {
  const ref = orders.doc(orderId);
  const order = (await ref.get()).data() as Order | undefined;
  if (!order || order.status !== OrderStatus.RELEASED || order.payoutId) return;
  const payee = await payeeRef(order);
  const saved = (await payee.get()).data()?.payout as Payout | undefined;
  if (!saved?.upiId) {
    await ref.update({payoutStatus: PayoutStatus.AWAITING_UPI});
    return;
  }
  // The key only moves on once an attempt has definitely failed, so retrying after a timeout
  // can't pay twice.
  const attempt = (order.payoutAttempts ?? 0) + 1;
  try {
    // A payout may already exist for this order (an earlier attempt that timed out, or one made
    // under the old orderId-only key before retries existed). Adopt it rather than paying twice.
    const existing = await rzp<{items?: {id: string; status?: string}[]}>(
      "GET", `/v1/payouts?account_number=${RAZORPAYX_ACCOUNT_NUMBER.value()}&reference_id=${encodeURIComponent(orderId)}`,
    );
    const live = existing.items?.find((p) => !DEAD_PAYOUT.includes(p.status ?? ""));
    if (live) {
      await recordPayout(ref, live.id, live.status === "processed" ? PayoutStatus.PAID : PayoutStatus.PROCESSING);
      return;
    }
    const payout = await ensureFundAccount(payee, saved, "SpareCode seller");
    const res = await rzp<{id: string; status?: string}>("POST", "/v1/payouts", {
      account_number: RAZORPAYX_ACCOUNT_NUMBER.value(),
      fund_account_id: payout.fundAccountId,
      amount: paise(order.sellerAmount),
      currency: "INR",
      mode: "UPI",
      purpose: "payout",
      queue_if_low_balance: true,
      reference_id: orderId,
      narration: "SpareCode sale",
    }, {"X-Payout-Idempotency": `${orderId}-${attempt}`});
    if (DEAD_PAYOUT.includes(res.status ?? "")) {
      throw new RazorpayError(400, {error: {description: `Payout ${res.id} ${res.status}`}});
    }
    await recordPayout(ref, res.id, PayoutStatus.PROCESSING);
  } catch (e) {
    logger.error("Payout failed", {orderId, attempt, error: String(e)});
    const definite = e instanceof RazorpayError && e.status >= 400 && e.status < 500;
    await ref.update({payoutStatus: PayoutStatus.FAILED, payoutId: null, ...(definite ? {payoutAttempts: attempt} : {})});
  }
}

const DEAD_PAYOUT = ["failed", "rejected", "reversed", "cancelled"];

/**
 * Notes a payout on the order, unless the webhook already reported this payout's result
 * (it can arrive before we get here) — then that result stands.
 */
async function recordPayout(ref: DocumentReference, payoutId: string, status: string) {
  await db.runTransaction(async (tx) => {
    const order = (await tx.get(ref)).data() as Order | undefined;
    if (!order || order.payoutId === payoutId || order.lastFailedPayoutId === payoutId) return;
    tx.update(ref, {payoutId, payoutStatus: status});
  });
}

/** HELD → RELEASED, then pays the seller. [check] can veto inside the transaction. */
export async function releaseOrder(orderId: string, check: (order: Order) => void = () => undefined) {
  const ref = orders.doc(orderId);
  await db.runTransaction(async (tx) => {
    const order = (await tx.get(ref)).data() as Order | undefined;
    if (!order) throw new HttpsError("not-found", "Order not found");
    check(order);
    tx.update(ref, {status: OrderStatus.RELEASED});
  });
  await payoutToSeller(orderId);
}

export const registerPayoutUpi = onCall({secrets: [RAZORPAY_KEY_SECRET]}, async (req) => {
  const uid = requireAuth(req);
  const d = req.data ?? {};
  const upiId = matches(d.upiId, UPI_ID, "Enter a valid UPI ID, like name@okaxis").toLowerCase();
  const givenName = optionalText(d.name, "Name", 120);
  const brandId = optionalText(d.brandId, "Brand", 100);

  let ref: DocumentReference = users.doc(uid);
  if (brandId) {
    ref = brands.doc(brandId);
    const brand = (await ref.get()).data() as Brand | undefined;
    if (!brand?.adminUids?.includes(uid)) throw new HttpsError("permission-denied", "You don't manage this brand");
  }

  // Confirms the UPI ID exists and gets the account holder's name.
  let status: Payout["status"] = "active";
  let name: string | null = givenName || null;
  try {
    const res = await rzp<{success?: boolean; customer_name?: string}>("POST", "/v1/payments/validate/vpa", {vpa: upiId});
    if (res.success === false) throw new HttpsError("invalid-argument", "We couldn't find that UPI ID");
    if (res.customer_name) name = res.customer_name;
  } catch (e) {
    if (e instanceof HttpsError) throw e;
    if (e instanceof RazorpayError && e.status === 400) throw new HttpsError("invalid-argument", "We couldn't find that UPI ID");
    logger.warn("UPI validation unavailable", {error: String(e)});
    status = "unverified";
  }

  const existing = (await ref.get()).data()?.payout as Payout | undefined;
  const payout: Payout = {...existing, method: "upi", upiId, name, status, updatedAt: Timestamp.now()};
  await ref.set({payout}, {merge: true});
  try {
    await ensureFundAccount(ref, payout, (req.auth?.token.name as string | undefined) ?? "SpareCode seller");
  } catch (e) {
    if (e instanceof RazorpayError) throw new HttpsError("invalid-argument", e.message);
    throw e;
  }

  // Pay anything that was waiting for this seller's UPI ID.
  const waiting = brandId ?
    await orders.where("status", "==", OrderStatus.RELEASED).where("payoutStatus", "==", PayoutStatus.AWAITING_UPI).get() :
    await orders.where("sellerId", "==", uid).where("payoutStatus", "==", PayoutStatus.AWAITING_UPI).get();
  for (const doc of waiting.docs) {
    const order = doc.data() as Order;
    if ((await payeeRef(order)).path === ref.path) await payoutToSeller(doc.id);
  }
  return {status, name};
});
