import {Timestamp} from "firebase-admin/firestore";
import type {CallableFunction, CallableRequest} from "firebase-functions/v2/https";
import {codeHashes, db, demoCodes, listingSecrets, listings, orders, users, brands} from "../../src/common";
import {codeHashId} from "../../src/listings";
import {fake} from "./fakeRazorpay";

export {fake};
export const HOUR = 60 * 60 * 1000;
export const DAY = 24 * HOUR;

const project = process.env.GCLOUD_PROJECT;

/** Wipes the emulator's Firestore and the fake Razorpay. */
export async function reset() {
  fake.reset();
  const res = await fetch(
    `http://${process.env.FIRESTORE_EMULATOR_HOST}/emulator/v1/projects/${project}/databases/(default)/documents`,
    {method: "DELETE"},
  );
  if (!res.ok) throw new Error(`Couldn't clear Firestore: ${res.status}`);
}

/** Calls a v2 callable's handler as [uid] (or signed out). */
export function call<T = any>(
  fn: CallableFunction<any, any>, data: unknown, uid?: string, token: Record<string, unknown> = {},
): Promise<T> {
  const req = {
    data,
    auth: uid ? {uid, token: {uid, sub: uid, ...token}, rawToken: "test"} : undefined,
    rawRequest: {headers: {}} as any,
    acceptsStreaming: false,
  } as unknown as CallableRequest;
  return Promise.resolve(fn.run(req)) as Promise<T>;
}

/** Asserts [p] rejects with an HttpsError of [code] (and optional message fragment). */
export async function rejectsWith(p: Promise<unknown>, code: string, message?: string | RegExp) {
  let err: any;
  try {
    await p;
  } catch (e) {
    err = e;
  }
  if (!err) throw new Error(`Expected ${code} but the call succeeded`);
  if (err.code !== code) throw new Error(`Expected ${code}, got ${err.code}: ${err.message}`);
  if (message && !(typeof message === "string" ? err.message.includes(message) : message.test(err.message))) {
    throw new Error(`Expected message ${message}, got: ${err.message}`);
  }
  return err;
}

export async function seedBrand(id = "swiggy", extra: Record<string, unknown> = {}) {
  await brands.doc(id).set({
    name: "Swiggy", logoUrl: "", color: "#f60", category: "Food", website: "swiggy.com", featured: false,
    verifier: "demo", verifierUrl: null, adminUids: [], ...extra,
  });
}

export async function seedDemoCode(brandId: string, code: string, used = false) {
  await demoCodes.doc(codeHashId(brandId, code)).set({brandId, used});
}

export async function seedUser(uid: string, extra: Record<string, unknown> = {}) {
  await users.doc(uid).set({name: uid, email: `${uid}@example.com`, ...extra});
}

export function upiPayout(upiId = "seller@okaxis") {
  return {method: "upi", upiId, name: "Seller", status: "active", contactId: "cont_x", fundAccountId: "fa_x",
    fundAccountUpi: upiId, updatedAt: Timestamp.now()};
}

export async function seedListing(id: string, extra: Record<string, unknown> = {}) {
  const data = {
    sellerId: "seller", sellerName: "Seller", brandId: "swiggy", brandName: "Swiggy", brandLogoUrl: "", brandColor: "",
    official: false, verified: true, isTest: false, title: "50% off", description: "", category: "Food", price: 100,
    expiresAt: Timestamp.fromMillis(Date.now() + 10 * DAY), status: "ACTIVE", buyerId: null, reservedBy: null,
    reservedUntil: null, razorpayOrderId: null, createdAt: Timestamp.now(), ...extra,
  };
  await listings.doc(id).set(data);
  return data;
}

export async function seedSecret(listingId: string, brandId: string, code: string, sellerId = "seller") {
  await listingSecrets.doc(listingId).set({code, sellerId, proofPath: ""});
  await codeHashes.doc(codeHashId(brandId, code)).set({listingId});
}

export async function seedOrder(id: string, extra: Record<string, unknown> = {}) {
  const now = Date.now();
  const data = {
    listingId: id, buyerId: "buyer", sellerId: "seller", brandName: "Swiggy", brandLogoUrl: "", title: "50% off",
    price: 100, platformFee: 10, sellerAmount: 90, status: "HELD", paymentId: "pay_seed", razorpayOrderId: "order_seed",
    payoutStatus: "held", payoutId: null, disputeReason: null, createdAt: Timestamp.fromMillis(now),
    releaseAt: Timestamp.fromMillis(now + 48 * HOUR), ...extra,
  };
  await orders.doc(id).set(data);
  return data;
}

export const get = async (ref: FirebaseFirestore.DocumentReference) => (await ref.get()).data();
export {db, listings, orders, users, codeHashes, listingSecrets, demoCodes, brands};
