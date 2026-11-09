import {getAuth} from "firebase-admin/auth";
import {FieldValue, Timestamp} from "firebase-admin/firestore";
import {HttpsError, onCall} from "firebase-functions/v2/https";
import {EMAIL, Order, OrderStatus, db, gifts, matches, optionalText, orders, requireAuth, text, users} from "./common";

const GIFTABLE = new Set<string>([OrderStatus.HELD, OrderStatus.RELEASED]);

async function giverName(uid: string, tokenName: unknown): Promise<string> {
  const name = (await users.doc(uid).get()).data()?.name;
  return (typeof name === "string" && name) || (typeof tokenName === "string" ? tokenName : "") || "A friend";
}

/**
 * Hands a bought coupon to someone else by email. If they already have an account with that email
 * verified it moves now; otherwise it waits until they sign up and call claimGifts, and the giver keeps it meanwhile.
 */
export const giftOrder = onCall(async (req) => {
  const uid = requireAuth(req);
  const orderId = text(req.data?.orderId, "orderId", 1, 128);
  const email = matches(req.data?.recipientEmail, EMAIL, "Enter a valid email address").toLowerCase();
  const message = optionalText(req.data?.message, "Message", 200);
  if (email === (req.auth?.token.email ?? "").toLowerCase()) {
    throw new HttpsError("invalid-argument", "You can't gift a coupon to yourself");
  }
  const fromName = await giverName(uid, req.auth?.token.name);
  // Only a verified owner of the email gets it straight away; anyone else must verify and claim.
  const found = await getAuth().getUserByEmail(email).catch(() => null);
  const recipient = found?.emailVerified ? found : null;
  const orderRef = orders.doc(orderId);
  const giftRef = gifts.doc();

  return db.runTransaction(async (tx) => {
    const order = (await tx.get(orderRef)).data() as Order | undefined;
    if (!order || order.buyerId !== uid) throw new HttpsError("not-found", "Order not found");
    if (!GIFTABLE.has(order.status)) {
      throw new HttpsError("failed-precondition", "Only coupons that aren't under review or refunded can be gifted");
    }
    if (order.pendingGiftTo) throw new HttpsError("failed-precondition", `Already gifted to ${order.pendingGiftTo}`);
    const base = {orderId, fromUid: uid, fromName, toEmail: email, message, createdAt: FieldValue.serverTimestamp()};
    if (recipient) {
      if (recipient.uid === uid) throw new HttpsError("invalid-argument", "You can't gift a coupon to yourself");
      tx.update(orderRef, {
        buyerId: recipient.uid,
        giftedFrom: fromName,
        pendingGiftTo: null,
        giftHistory: FieldValue.arrayUnion({fromUid: uid, toUid: recipient.uid, at: Timestamp.now(), message}),
      });
      tx.set(giftRef, {...base, toUid: recipient.uid, status: "sent"});
      return {status: "sent"};
    }
    tx.update(orderRef, {pendingGiftTo: email});
    tx.set(giftRef, {...base, toUid: null, status: "pending"});
    return {status: "pending"};
  });
});

/** Moves gifts sent to this user's email before they had an account. Call after sign-in. */
export const claimGifts = onCall(async (req) => {
  const uid = requireAuth(req);
  const email = (req.auth?.token.email ?? "").toLowerCase();
  if (!email || req.auth?.token.email_verified !== true) return {claimed: 0};

  const pending = await gifts.where("toEmail", "==", email).where("status", "==", "pending").get();
  let claimed = 0;
  for (const doc of pending.docs) {
    const gift = doc.data();
    const orderRef = orders.doc(gift.orderId);
    const moved = await db.runTransaction(async (tx) => {
      const order = (await tx.get(orderRef)).data() as Order | undefined;
      // The giver may have used, disputed or re-gifted it since; then the gift lapses.
      if (!order || order.buyerId !== gift.fromUid || order.pendingGiftTo !== email || !GIFTABLE.has(order.status)) {
        tx.update(doc.ref, {status: "expired"});
        return false;
      }
      tx.update(orderRef, {
        buyerId: uid,
        giftedFrom: gift.fromName,
        pendingGiftTo: null,
        giftHistory: FieldValue.arrayUnion({fromUid: gift.fromUid, toUid: uid, at: Timestamp.now(), message: gift.message ?? ""}),
      });
      tx.update(doc.ref, {status: "sent", toUid: uid, claimedAt: FieldValue.serverTimestamp()});
      return true;
    });
    if (moved) claimed++;
  }
  return {claimed};
});
