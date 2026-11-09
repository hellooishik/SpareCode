import {Timestamp} from "firebase-admin/firestore";
import {HttpsError, onCall} from "firebase-functions/v2/https";
import {Brand, Categories, Listing, ListingStatus, brands, db, listingSecrets, listings, requireAdmin, text} from "./common";
import {listingTerms, retireListing, saveListing, takeDown} from "./listings";

/** Listings per purge transaction: each one is an update plus a code-hash delete, so ≤400 writes. */
const PURGE_CHUNK = 200;

/**
 * Lists a code as an official coupon sold by the brand itself. `official` routes the payout to the
 * brand's UPI ID (see payeeRef in payouts.ts); sellerId is a placeholder no user can sign in as.
 */
export const adminCreateListing = onCall(async (req) => {
  requireAdmin(req);
  const d = req.data ?? {};
  const brandId = text(d.brandId, "Brand", 1, 100);
  const title = text(d.title, "Offer", 3, 120);
  const code = text(d.code, "Coupon code", 3, 64);
  const {price, expiresAt} = listingTerms(d.price, d.expiresAt);
  const brand = (await brands.doc(brandId).get()).data() as Brand | undefined;
  if (!brand) throw new HttpsError("not-found", "Unknown brand");

  const listing: Listing = {
    sellerId: `brand:${brandId}`,
    sellerName: brand.name,
    brandId,
    brandName: brand.name,
    brandLogoUrl: brand.logoUrl ?? "",
    brandColor: brand.color ?? "",
    official: true,
    verified: false,
    isTest: d.isTest === true,
    title,
    description: "",
    category: Categories.includes(brand.category) ? brand.category : "Other",
    price,
    expiresAt: Timestamp.fromMillis(expiresAt),
    status: ListingStatus.ACTIVE,
    buyerId: null,
    reservedBy: null,
    reservedUntil: null,
    razorpayOrderId: null,
    createdAt: Timestamp.now(),
  };
  return {listingId: await saveListing(listing, code, "")};
});

export const adminRemoveListing = onCall(async (req) => {
  requireAdmin(req);
  await takeDown(text(req.data?.listingId, "listingId", 1, 128), () => true);
  return {};
});

/** Takes every live test coupon off sale. Reserved and sold ones are left alone. Returns how many. */
export const adminPurgeTestListings = onCall(async (req) => {
  requireAdmin(req);
  const ids = (await listings.where("isTest", "==", true).where("status", "==", ListingStatus.ACTIVE).get())
    .docs.map((doc) => doc.id);
  let removed = 0;
  for (let i = 0; i < ids.length; i += PURGE_CHUNK) {
    const chunk = ids.slice(i, i + PURGE_CHUNK);
    removed += await db.runTransaction(async (tx) => {
      const docs = await tx.getAll(...chunk.map((id) => listings.doc(id)));
      const secrets = await tx.getAll(...chunk.map((id) => listingSecrets.doc(id)));
      let n = 0;
      docs.forEach((doc, j) => {
        const listing = doc.data() as Listing | undefined;
        // Re-checked inside the transaction: a buyer may have reserved it since the query.
        if (listing?.isTest !== true || listing.status !== ListingStatus.ACTIVE) return;
        retireListing(tx, doc.id, listing, secrets[j].data());
        n++;
      });
      return n;
    });
  }
  return {removed};
});
