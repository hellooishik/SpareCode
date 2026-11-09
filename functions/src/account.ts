import {getAuth} from "firebase-admin/auth";
import {getStorage} from "firebase-admin/storage";
import {logger} from "firebase-functions";
import {HttpsError, onCall} from "firebase-functions/v2/https";
import {ListingStatus, OrderStatus, codeHashes, db, listingSecrets, listings, orders, requireAuth, users} from "./common";
import {codeHashId} from "./listings";

const OPEN = [OrderStatus.HELD, OrderStatus.DISPUTED];

export const deleteAccount = onCall(async (req) => {
  const uid = requireAuth(req);
  const [bought, sold] = await Promise.all([
    orders.where("buyerId", "==", uid).where("status", "in", OPEN).limit(1).get(),
    orders.where("sellerId", "==", uid).where("status", "in", OPEN).limit(1).get(),
  ]);
  if (!bought.empty || !sold.empty) {
    throw new HttpsError("failed-precondition", "Finish your open orders first, then delete your account");
  }

  const mine = await listings.where("sellerId", "==", uid).get();
  const reserved = mine.docs.some((doc) => doc.data().status === ListingStatus.RESERVED);
  if (reserved) throw new HttpsError("failed-precondition", "Someone is buying one of your coupons. Try again shortly");

  const writer = db.bulkWriter();
  for (const doc of mine.docs) {
    const listing = doc.data();
    if (listing.status === ListingStatus.SOLD) continue;
    const secret = (await listingSecrets.doc(doc.id).get()).data();
    if (secret) writer.delete(codeHashes.doc(codeHashId(listing.brandId, secret.code)));
    writer.delete(listingSecrets.doc(doc.id));
    if (listing.status === ListingStatus.ACTIVE) writer.update(doc.ref, {status: ListingStatus.REMOVED});
  }
  writer.delete(users.doc(uid));
  await writer.close();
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
