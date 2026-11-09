import {getApps, initializeApp} from "firebase-admin/app";
import {getFirestore, Timestamp} from "firebase-admin/firestore";
import {defineInt, defineSecret, defineString} from "firebase-functions/params";
import {CallableRequest, HttpsError} from "firebase-functions/v2/https";

if (!getApps().length) initializeApp();
export const db = getFirestore();

export const RAZORPAY_KEY_ID = defineString("RAZORPAY_KEY_ID");
export const RAZORPAY_KEY_SECRET = defineSecret("RAZORPAY_KEY_SECRET");
export const RAZORPAY_WEBHOOK_SECRET = defineSecret("RAZORPAY_WEBHOOK_SECRET");
export const BRAND_API_KEYS = defineSecret("BRAND_API_KEYS");
export const PLATFORM_FEE_PERCENT = defineInt("PLATFORM_FEE_PERCENT", {default: 10});
/** RazorpayX business account that seller payouts are debited from. */
export const RAZORPAYX_ACCOUNT_NUMBER = defineString("RAZORPAYX_ACCOUNT_NUMBER");

export const HOLD_MS = 48 * 60 * 60 * 1000;
export const RESERVATION_MS = 10 * 60 * 1000;
/** Listings must outlive the payout hold, so a buyer can still dispute a dead code. */
export const MIN_LISTING_EXPIRY_MS = 72 * 60 * 60 * 1000;
/** Checkout refuses coupons that would expire before the hold ends (plus an hour of slack). */
export const CHECKOUT_MIN_EXPIRY_MS = HOLD_MS + 60 * 60 * 1000;
export const MAX_PAYOUT_ATTEMPTS = 5;
/** A dispute stuck in RESOLVING longer than this (crashed mid-way) can be resolved again. */
export const RESOLVING_STALE_MS = 10 * 60 * 1000;
/** A deleteAccount that crashed leaves `deleting` set; ignore it after this long. */
export const DELETING_STALE_MS = 60 * 60 * 1000;

export const ListingStatus = {ACTIVE: "ACTIVE", RESERVED: "RESERVED", SOLD: "SOLD", REMOVED: "REMOVED"} as const;
export const OrderStatus = {
  HELD: "HELD", RELEASED: "RELEASED", DISPUTED: "DISPUTED", RESOLVING: "RESOLVING", REFUNDED: "REFUNDED",
} as const;
export const PayoutStatus = {
  HELD: "held", AWAITING_UPI: "awaiting_upi", PROCESSING: "processing", PAID: "paid", FAILED: "failed", REFUNDED: "refunded",
} as const;
export const Categories = ["Food", "Shopping", "Travel", "Entertainment", "Electronics", "Other"];

export const listings = db.collection("listings");
export const listingSecrets = db.collection("listingSecrets");
export const codeHashes = db.collection("codeHashes");
/** Registry of genuine SpareCode demo codes; any other code is treated as fake when selling. */
export const demoCodes = db.collection("demoCodes");
export const gifts = db.collection("gifts");
export const orders = db.collection("orders");
export const brands = db.collection("brands");
export const users = db.collection("users");

/** Where a seller (or brand) is paid: a UPI ID registered as a RazorpayX fund account by registerPayoutUpi. */
export interface Payout {
  method: "upi";
  upiId: string;
  name: string | null;
  status: "active" | "unverified";
  contactId?: string;
  fundAccountId?: string;
  /** The UPI ID [fundAccountId] was created for; differs after the user changes their UPI ID. */
  fundAccountUpi?: string;
  updatedAt: Timestamp;
}

export interface Brand {
  name: string;
  logoUrl: string;
  color: string;
  category: string;
  website: string;
  featured: boolean;
  verifier: "none" | "demo" | "http";
  verifierUrl: string | null;
  adminUids: string[];
  payout?: Payout;
}

export interface Listing {
  sellerId: string;
  sellerName: string;
  brandId: string;
  brandName: string;
  brandLogoUrl: string;
  brandColor: string;
  official: boolean;
  verified: boolean;
  /** Demo or QA coupon. The app badges it and admins can purge all of them at once. */
  isTest: boolean;
  title: string;
  description: string;
  category: string;
  price: number;
  expiresAt: Timestamp;
  status: string;
  buyerId: string | null;
  reservedBy: string | null;
  reservedUntil: Timestamp | null;
  razorpayOrderId: string | null;
  createdAt: Timestamp;
}

export interface Order {
  listingId: string;
  buyerId: string;
  sellerId: string;
  brandName: string;
  brandLogoUrl: string;
  title: string;
  price: number;
  platformFee: number;
  sellerAmount: number;
  status: string;
  paymentId: string;
  razorpayOrderId: string;
  payoutStatus: string;
  payoutId: string | null;
  /** Payout attempts whose idempotency key is used up (failed for sure). The next key is `${orderId}-${n + 1}`. */
  payoutAttempts?: number;
  refundId?: string | null;
  resolvingAt?: Timestamp;
  /** Set by the webhook when a payout fails, so a late payoutToSeller write doesn't hide it. */
  lastFailedPayoutId?: string;
  disputeReason: string | null;
  createdAt: Timestamp;
  releaseAt: Timestamp;
  giftHistory?: GiftHop[];
  giftedFrom?: string | null;
  pendingGiftTo?: string | null;
}

export interface GiftHop {
  fromUid: string;
  toUid: string;
  at: Timestamp;
  message: string;
}

export function requireAuth(req: CallableRequest): string {
  if (!req.auth) throw new HttpsError("unauthenticated", "Please sign in again");
  return req.auth.uid;
}

export function requireAdmin(req: CallableRequest): string {
  const uid = requireAuth(req);
  if (req.auth?.token.admin !== true) throw new HttpsError("permission-denied", "Admins only");
  return uid;
}

/** Fixed-window per-user rate limit, stored at users/{uid}/meta/{name}. */
export async function rateLimit(uid: string, name: string, perHour: number, message: string) {
  const limitRef = users.doc(uid).collection("meta").doc(name);
  await db.runTransaction(async (tx) => {
    const now = Date.now();
    const data = (await tx.get(limitRef)).data();
    const windowStart = data?.windowStart?.toMillis?.() ?? 0;
    const count = now - windowStart < 60 * 60 * 1000 ? (data?.count ?? 0) : 0;
    if (count >= perHour) throw new HttpsError("resource-exhausted", message);
    tx.set(limitRef, {count: count + 1, windowStart: count === 0 ? Timestamp.fromMillis(now) : data?.windowStart});
  });
}

export function text(value: unknown, field: string, min = 1, max = 500): string {
  const s = typeof value === "string" ? value.trim() : "";
  if (s.length < min || s.length > max) {
    throw new HttpsError("invalid-argument", `${field} must be ${min}-${max} characters`);
  }
  return s;
}

export function optionalText(value: unknown, field: string, max = 500): string {
  return value == null || value === "" ? "" : text(value, field, 0, max);
}

export function matches(value: unknown, pattern: RegExp, message: string): string {
  const s = typeof value === "string" ? value.trim() : "";
  if (!pattern.test(s)) throw new HttpsError("invalid-argument", message);
  return s;
}

export const EMAIL = /^[^\s@]+@[^\s@]+\.[^\s@]+$/;

export function faviconFor(website: string): string {
  const domain = website.replace(/^https?:\/\//, "").replace(/\/.*$/, "");
  return `https://www.google.com/s2/favicons?domain=${domain}&sz=128`;
}
