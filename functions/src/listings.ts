import {createHash} from "node:crypto";
import {logger} from "firebase-functions";
import {DocumentData, FieldValue, Timestamp, Transaction} from "firebase-admin/firestore";
import {HttpsError, onCall} from "firebase-functions/v2/https";
import {
  BRAND_API_KEYS, Brand, Categories, Listing, ListingStatus, MIN_LISTING_EXPIRY_MS, brands, codeHashes, db,
  listingSecrets, listings, demoCodes, optionalText, rateLimit, requireAuth, text, users,
} from "./common";

const MAX_EXPIRY_MS = 2 * 365 * 24 * 60 * 60 * 1000;
const CHECKS_PER_HOUR = 30;
const VERIFIER_MAX_BYTES = 64 * 1024;

/** Reads at most [max] bytes of the body; anything bigger is rejected. */
async function cappedText(res: Response, max: number): Promise<string> {
  if (!res.body) return "";
  const reader = res.body.getReader();
  const chunks: Uint8Array[] = [];
  let size = 0;
  for (;;) {
    const {done, value} = await reader.read();
    if (done) break;
    size += value.byteLength;
    if (size > max) {
      await reader.cancel();
      throw new Error("Verifier response too large");
    }
    chunks.push(value);
  }
  return Buffer.concat(chunks).toString("utf8");
}

export function codeHashId(brandId: string, code: string): string {
  const normalized = code.replace(/\s+/g, "").toUpperCase();
  return createHash("sha256").update(`${brandId}:${normalized}`).digest("hex");
}

type Verdict = "valid" | "invalid" | "unknown";

async function verifyCode(brandId: string, brand: Brand, code: string): Promise<Verdict> {
  if (brand.verifier === "demo") return code.toUpperCase().includes("INVALID") ? "invalid" : "valid";
  if (brand.verifier !== "http" || !brand.verifierUrl) return "unknown";
  try {
    if (new URL(brand.verifierUrl).protocol !== "https:") throw new Error("Verifier URL must be https");
    const keys = JSON.parse(BRAND_API_KEYS.value() || "{}") as Record<string, string>;
    const res = await fetch(brand.verifierUrl, {
      method: "POST",
      headers: {"Content-Type": "application/json", "Authorization": `Bearer ${keys[brandId] ?? ""}`},
      body: JSON.stringify({code}),
      redirect: "error",
      signal: AbortSignal.timeout(8_000),
    });
    if (!res.ok) return "unknown";
    const body = JSON.parse(await cappedText(res, VERIFIER_MAX_BYTES)) as {valid?: unknown};
    return body.valid === true ? "valid" : body.valid === false ? "invalid" : "unknown";
  } catch (e) {
    logger.warn("Brand verifier failed", {brandId, error: String(e)});
    return "unknown";
  }
}

const FAKE_MESSAGE = "This code isn't recognised. It looks fake or already used.";

export const EXPIRY_MESSAGE = "The coupon must be valid for at least another 3 days";

/** Checks a price (whole rupees) and expiry (epoch ms) from a callable; returns them as numbers. */
export function listingTerms(rawPrice: unknown, rawExpiresAt: unknown): {price: number; expiresAt: number} {
  const price = Number(rawPrice);
  const expiresAt = Number(rawExpiresAt);
  if (!Number.isInteger(price) || price < 1 || price > 100_000) {
    throw new HttpsError("invalid-argument", "Price must be between ₹1 and ₹1,00,000");
  }
  if (!Number.isFinite(expiresAt) || expiresAt > Date.now() + MAX_EXPIRY_MS) {
    throw new HttpsError("invalid-argument", "Pick a valid future expiry date");
  }
  if (expiresAt < Date.now() + MIN_LISTING_EXPIRY_MS) throw new HttpsError("invalid-argument", EXPIRY_MESSAGE);
  return {price, expiresAt};
}

/**
 * Creates a listing with its secret code and code hash in one transaction. Fails if the code is
 * already listed, and claims it in the demo registry so it can't be listed twice.
 */
export async function saveListing(listing: Listing, code: string, proofPath: string): Promise<string> {
  const listingRef = listings.doc();
  const hashRef = codeHashes.doc(codeHashId(listing.brandId, code));
  const demoRef = demoCodes.doc(codeHashId(listing.brandId, code));
  await db.runTransaction(async (tx) => {
    const [hash, demo] = await Promise.all([tx.get(hashRef), tx.get(demoRef)]);
    if (hash.exists) throw new HttpsError("already-exists", "This code has already been listed");
    // Claim the demo code so it can't be listed twice, even by two sellers at once.
    if (demo.exists) {
      if (demo.data()?.used === true) throw new HttpsError("invalid-argument", FAKE_MESSAGE);
      tx.update(demoRef, {used: true, usedBy: listing.sellerId, usedAt: FieldValue.serverTimestamp()});
    }
    tx.create(listingRef, listing);
    tx.create(listingSecrets.doc(listingRef.id), {code, sellerId: listing.sellerId, proofPath});
    tx.create(hashRef, {listingId: listingRef.id, createdAt: FieldValue.serverTimestamp()});
  });
  return listingRef.id;
}

/**
 * Takes a live listing off sale in [tx]: marks it REMOVED and frees its code hash. The secret is
 * kept so the seller can still see their code. Writes only; read [listing] and [secret] first.
 */
export function retireListing(tx: Transaction, id: string, listing: Listing, secret: DocumentData | undefined) {
  tx.update(listings.doc(id), {status: ListingStatus.REMOVED});
  if (secret) tx.delete(codeHashes.doc(codeHashId(listing.brandId, secret.code)));
}

/** Removes one ACTIVE listing that [allowed] accepts; anything else reads as not found. */
export async function takeDown(listingId: string, allowed: (listing: Listing) => boolean) {
  await db.runTransaction(async (tx) => {
    const listing = (await tx.get(listings.doc(listingId))).data() as Listing | undefined;
    if (!listing || !allowed(listing)) throw new HttpsError("not-found", "Listing not found");
    if (listing.status !== ListingStatus.ACTIVE) {
      throw new HttpsError("failed-precondition", "Only live listings can be removed");
    }
    const secret = (await tx.get(listingSecrets.doc(listingId))).data();
    retireListing(tx, listingId, listing, secret);
  });
}

/**
 * Genuine-coupon check. A partner brand's live API decides when it has one; otherwise only codes in
 * the SpareCode demo registry that haven't been listed yet are accepted.
 */
async function genuineCheck(brandId: string, brand: Brand, code: string): Promise<Verdict> {
  if (brand.verifier === "http") {
    const verdict = await verifyCode(brandId, brand, code);
    if (verdict !== "unknown") return verdict;
  }
  const entry = (await demoCodes.doc(codeHashId(brandId, code)).get()).data();
  return entry && entry.used === false ? "valid" : "invalid";
}

export const createListing = onCall({secrets: [BRAND_API_KEYS]}, async (req) => {
  const uid = requireAuth(req);
  const d = req.data ?? {};
  const brandId = text(d.brandId, "Brand", 1, 100);
  const title = text(d.title, "Offer", 3, 120);
  const description = optionalText(d.description, "Terms", 1000);
  const category = Categories.includes(d.category) ? d.category as string : "Other";
  const code = text(d.code, "Coupon code", 3, 64);
  const {price, expiresAt} = listingTerms(d.price, d.expiresAt);
  const proofPath = text(d.proofPath, "Coupon photo", 1, 300);
  if (!proofPath.startsWith(`proofs/${uid}/`)) throw new HttpsError("invalid-argument", "Upload a photo of your coupon");
  if (d.declaration !== true) {
    throw new HttpsError("invalid-argument", "Confirm the coupon is unused and genuine");
  }
  // Same verifier as checkCoupon, so the same limit (own bucket).
  await rateLimit(uid, "listLimits", CHECKS_PER_HOUR, "Too many listings. Try again in an hour");

  const brandRef = brands.doc(brandId);
  const userRef = users.doc(uid);
  const [brandSnap, userSnap] = await Promise.all([brandRef.get(), userRef.get()]);
  const brand = brandSnap.data() as Brand | undefined;
  if (!brand) throw new HttpsError("not-found", "Unknown brand");

  // Sellers can list before adding a UPI ID; payouts wait for it. Brand admins list as official.
  const official = brand.adminUids?.includes(uid) ?? false;

  const verdict = await genuineCheck(brandId, brand, code);
  if (verdict === "invalid") throw new HttpsError("invalid-argument", FAKE_MESSAGE);

  const listing: Listing = {
    sellerId: uid,
    sellerName: official ? brand.name : (userSnap.data()?.name ?? req.auth?.token.name ?? ""),
    brandId,
    brandName: brand.name,
    brandLogoUrl: brand.logoUrl ?? "",
    brandColor: brand.color ?? "",
    official,
    verified: verdict === "valid",
    isTest: false,
    title,
    description,
    category,
    price,
    expiresAt: Timestamp.fromMillis(expiresAt),
    status: ListingStatus.ACTIVE,
    buyerId: null,
    reservedBy: null,
    reservedUntil: null,
    razorpayOrderId: null,
    createdAt: Timestamp.now(),
  };
  const listingId = await saveListing(listing, code, proofPath);
  return {listingId, verified: listing.verified};
});

export const removeListing = onCall(async (req) => {
  const uid = requireAuth(req);
  const listingId = text(req.data?.listingId, "listingId", 1, 128);
  await takeDown(listingId, (listing) => listing.sellerId === uid);
  return {};
});

interface Check {
  id: "format" | "expiry" | "duplicate" | "brand";
  label: string;
  status: "pass" | "fail" | "skipped";
  message: string;
}

/** Read-only checks the app runs before listing. A pass doesn't guarantee the code works. */
export const checkCoupon = onCall({secrets: [BRAND_API_KEYS]}, async (req) => {
  const uid = requireAuth(req);
  const d = req.data ?? {};
  const brandId = text(d.brandId, "Brand", 1, 100);
  const code = typeof d.code === "string" ? d.code.trim() : "";
  const expiresAt = Number(d.expiresAt);

  // Light per-user rate limit so the checker can't be used to probe codes.
  await rateLimit(uid, "checkLimits", CHECKS_PER_HOUR, "Too many checks. Try again in an hour");

  const brand = (await brands.doc(brandId).get()).data() as Brand | undefined;
  if (!brand) throw new HttpsError("not-found", "Unknown brand");

  const checks: Check[] = [];
  const formatOk = code.length >= 3 && code.length <= 64 && !/\s/.test(code);
  checks.push({
    id: "format", label: "Code format", status: formatOk ? "pass" : "fail",
    message: formatOk ? "Looks like a valid code" : "Codes are 3-64 characters with no spaces",
  });
  const expiryOk = Number.isFinite(expiresAt) && expiresAt >= Date.now() + MIN_LISTING_EXPIRY_MS;
  checks.push({
    id: "expiry", label: "Expiry date", status: expiryOk ? "pass" : "fail",
    message: expiryOk ? "Still valid" : EXPIRY_MESSAGE,
  });
  const duplicate = formatOk && (await codeHashes.doc(codeHashId(brandId, code)).get()).exists;
  checks.push({
    id: "duplicate", label: "Not listed before", status: !formatOk ? "skipped" : duplicate ? "fail" : "pass",
    message: duplicate ? "This code is already listed on SpareCode" : formatOk ? "No one else has listed this code" : "Fix the code first",
  });
  const verdict = formatOk ? await genuineCheck(brandId, brand, code) : "unknown";
  checks.push({
    id: "brand", label: "Genuine coupon check",
    status: verdict === "valid" ? "pass" : verdict === "invalid" ? "fail" : "skipped",
    message: verdict === "valid" ?
      (brand.verifier === "http" ? `Confirmed by ${brand.name}` : "Genuine SpareCode demo code") :
      verdict === "invalid" ? FAKE_MESSAGE : "Fix the code first",
  });
  return {checks, verified: verdict === "valid", ok: checks.every((c) => c.status !== "fail")};
});
