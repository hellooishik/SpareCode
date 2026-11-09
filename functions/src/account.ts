import {getAuth} from "firebase-admin/auth";
import {getStorage} from "firebase-admin/storage";
import {logger} from "firebase-functions";
import {FieldValue} from "firebase-admin/firestore";
import {HttpsError, onCall} from "firebase-functions/v2/https";
import {ListingStatus, OrderStatus, codeHashes, db, listingSecrets, listings, orders, requireAuth, users} from "./common";
import {codeHashId} from "./listings";

const OPEN = [OrderStatus.HELD, OrderStatus.DISPUTED, OrderStatus.RESOLVING];

export const deleteAccount = onCall(async (req) => {
  const uid = requireAuth(req);
  const userRef = users.doc(uid);
  // From here startCheckout refuses this seller's listings, so none can get reserved under us.
  await userRef.set({deleting: true, deletingAt: FieldValue.serverTimestamp()}, {merge: true});
  const abort = async (message: string) => {
    await userRef.update({deleting: FieldValue.delete(), deletingAt: FieldValue.delete()}).catch(() => undefined);
    throw new HttpsError("failed-precondition", message);
  };
  const [bought, sold] = await Promise.all([
    orders.where("buyerId", "==", uid).where("status", "in", OPEN).limit(1).get(),
    orders.where("sellerId", "==", uid).where("status", "in", OPEN).limit(1).get(),
  ]);
  if (!bought.empty || !sold.empty) await abort("Finish your open orders first, then delete your account");

  const mine = await listings.where("sellerId", "==", uid).get();
  for (const doc of mine.docs) {
    const busy = await db.runTransaction(async (tx) => {
      const listing = (await tx.get(doc.ref)).data();
      if (!listing || listing.status === ListingStatus.SOLD) return false;
      if (listing.status !== ListingStatus.ACTIVE && listing.status !== ListingStatus.REMOVED) return true;
      const secretRef = listingSecrets.doc(doc.id);
      const secret = (await tx.get(secretRef)).data();
      if (secret) tx.delete(codeHashes.doc(codeHashId(listing.brandId, secret.code)));
      tx.delete(secretRef);
      if (listing.status === ListingStatus.ACTIVE) tx.update(doc.ref, {status: ListingStatus.REMOVED});
      return false;
    });
    if (busy) await abort("Someone is buying one of your coupons. Try again shortly");
  }
  await userRef.delete();
  // Profile photo and proof screenshots. Proofs of sold coupons go too: the order record stays
  // for tax purposes, the screenshot isn't needed once the user leaves.
  const bucket = getStorage().bucket();
  await Promise.all([
    bucket.deleteFiles({prefix: `proofs/${uid}/`}),
    bucket.deleteFiles({prefix: `avatars/${uid}`}),
  ]).catch((e) => logger.warn("Couldn't delete all files for user", {uid, error: String(e)}));
  await getAuth().deleteUser(uid);
  return {};
});
