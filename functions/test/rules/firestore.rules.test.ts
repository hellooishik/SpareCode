import {readFileSync} from "node:fs";
import {resolve} from "node:path";
import {
  RulesTestEnvironment, assertFails, assertSucceeds, initializeTestEnvironment,
} from "@firebase/rules-unit-testing";
import {
  deleteDoc, doc, getDoc, getDocs, collection, serverTimestamp, setDoc, setLogLevel, updateDoc,
} from "firebase/firestore";

// Denied writes are expected here; don't log each one.
setLogLevel("silent");
import {afterAll, beforeAll, beforeEach, describe, it} from "vitest";

let env: RulesTestEnvironment;

const SELLER = "seller1";
const BUYER = "buyer1";
const STRANGER = "stranger1";

const db = (uid?: string, claims: Record<string, unknown> = {}) =>
  (uid ? env.authenticatedContext(uid, claims) : env.unauthenticatedContext()).firestore();
const admin = () => db("admin1", {admin: true});

beforeAll(async () => {
  env = await initializeTestEnvironment({
    projectId: "demo-sparecode-rules",
    firestore: {rules: readFileSync(resolve(__dirname, "../../../firestore.rules"), "utf8")},
  });
});
afterAll(() => env.cleanup());

beforeEach(async () => {
  await env.clearFirestore();
  await env.withSecurityRulesDisabled(async (ctx) => {
    const fs = ctx.firestore();
    await setDoc(doc(fs, "listings/L1"), {sellerId: SELLER, status: "SOLD", buyerId: BUYER, price: 100});
    await setDoc(doc(fs, "listings/L2"), {sellerId: SELLER, status: "ACTIVE", price: 50});
    await setDoc(doc(fs, "listingSecrets/L1"), {code: "SECRET1", sellerId: SELLER, proofPath: "proofs/seller1/a.jpg"});
    await setDoc(doc(fs, "listingSecrets/L2"), {code: "SECRET2", sellerId: SELLER, proofPath: "proofs/seller1/b.jpg"});
    await setDoc(doc(fs, "orders/L1"), {listingId: "L1", buyerId: BUYER, sellerId: SELLER, status: "HELD"});
    await setDoc(doc(fs, "codeHashes/h1"), {listingId: "L1"});
    await setDoc(doc(fs, "brands/swiggy"), {name: "Swiggy", adminUids: ["brandAdmin"]});
    await setDoc(doc(fs, "users/buyer1"), {name: "Buyer", email: "b@x.com", createdAt: 1});
    await setDoc(doc(fs, "disputes/L1"), {orderId: "L1", buyerId: BUYER, sellerId: SELLER, status: "OPEN"});
    await setDoc(doc(fs, "brandApplications/A1"), {uid: STRANGER, brandName: "Acme", status: "PENDING"});
    await setDoc(doc(fs, "gifts/G1"), {fromUid: BUYER, toUid: STRANGER});
  });
});

describe("listingSecrets", () => {
  it("seller can read their own secret", async () => {
    await assertSucceeds(getDoc(doc(db(SELLER), "listingSecrets/L1")));
    await assertSucceeds(getDoc(doc(db(SELLER), "listingSecrets/L2")));
  });
  it("buyer with an order can read it", async () => {
    await assertSucceeds(getDoc(doc(db(BUYER), "listingSecrets/L1")));
  });
  it("buyer cannot read a secret for a listing they have not bought", async () => {
    await assertFails(getDoc(doc(db(BUYER), "listingSecrets/L2")));
  });
  it("other users and anonymous cannot read", async () => {
    await assertFails(getDoc(doc(db(STRANGER), "listingSecrets/L1")));
    await assertFails(getDoc(doc(db(), "listingSecrets/L1")));
  });
  it("admins have no special read access to codes", async () => {
    await assertFails(getDoc(doc(admin(), "listingSecrets/L1")));
  });
  it("cannot be listed as a collection", async () => {
    await assertFails(getDocs(collection(db(SELLER), "listingSecrets")));
  });
  it("cannot be written by anyone", async () => {
    await assertFails(setDoc(doc(db(SELLER), "listingSecrets/L3"), {code: "X", sellerId: SELLER}));
    await assertFails(updateDoc(doc(db(SELLER), "listingSecrets/L1"), {code: "CHANGED"}));
    await assertFails(deleteDoc(doc(db(SELLER), "listingSecrets/L1")));
  });
});

describe("server-only collections", () => {
  it("clients cannot write listings", async () => {
    await assertFails(setDoc(doc(db(SELLER), "listings/new"), {sellerId: SELLER, status: "ACTIVE", price: 1}));
    await assertFails(updateDoc(doc(db(SELLER), "listings/L2"), {price: 1}));
    await assertFails(updateDoc(doc(db(BUYER), "listings/L2"), {status: "SOLD", buyerId: BUYER}));
    await assertFails(deleteDoc(doc(db(SELLER), "listings/L2")));
    await assertFails(setDoc(doc(admin(), "listings/new"), {sellerId: "x"}));
  });
  it("signed-in users can read listings, anonymous cannot", async () => {
    await assertSucceeds(getDoc(doc(db(STRANGER), "listings/L2")));
    await assertFails(getDoc(doc(db(), "listings/L2")));
  });
  it("clients cannot write orders", async () => {
    await assertFails(setDoc(doc(db(BUYER), "orders/L2"), {buyerId: BUYER, sellerId: SELLER}));
    await assertFails(updateDoc(doc(db(BUYER), "orders/L1"), {status: "RELEASED"}));
    await assertFails(updateDoc(doc(db(SELLER), "orders/L1"), {payoutStatus: "paid"}));
    await assertFails(deleteDoc(doc(db(BUYER), "orders/L1")));
  });
  it("clients cannot write codeHashes or read them", async () => {
    await assertFails(setDoc(doc(db(SELLER), "codeHashes/h2"), {listingId: "L2"}));
    await assertFails(deleteDoc(doc(db(SELLER), "codeHashes/h1")));
    await assertFails(getDoc(doc(db(SELLER), "codeHashes/h1")));
  });
  it("clients cannot write brands, including brand admins", async () => {
    await assertFails(setDoc(doc(db(STRANGER), "brands/new"), {name: "Fake"}));
    await assertFails(updateDoc(doc(db("brandAdmin"), "brands/swiggy"), {payout: {upiId: "x@y"}}));
    await assertFails(updateDoc(doc(admin(), "brands/swiggy"), {name: "Hacked"}));
    await assertSucceeds(getDoc(doc(db(STRANGER), "brands/swiggy")));
  });
  it("clients cannot write disputes or gifts", async () => {
    await assertFails(setDoc(doc(db(BUYER), "disputes/L2"), {buyerId: BUYER, sellerId: SELLER}));
    await assertFails(updateDoc(doc(db(BUYER), "disputes/L1"), {status: "RESOLVED"}));
    await assertFails(setDoc(doc(db(BUYER), "gifts/G2"), {fromUid: BUYER, toUid: STRANGER}));
  });
});

describe("orders and disputes visibility", () => {
  it("buyer and seller can read their order, others cannot", async () => {
    await assertSucceeds(getDoc(doc(db(BUYER), "orders/L1")));
    await assertSucceeds(getDoc(doc(db(SELLER), "orders/L1")));
    await assertFails(getDoc(doc(db(STRANGER), "orders/L1")));
    await assertFails(getDoc(doc(db(), "orders/L1")));
  });
  it("admin can read orders, disputes and brand applications", async () => {
    await assertSucceeds(getDoc(doc(admin(), "orders/L1")));
    await assertSucceeds(getDocs(collection(admin(), "orders")));
    await assertSucceeds(getDoc(doc(admin(), "disputes/L1")));
    await assertSucceeds(getDocs(collection(admin(), "disputes")));
    await assertSucceeds(getDocs(collection(admin(), "brandApplications")));
  });
  it("non-admin cannot list orders, disputes or brand applications", async () => {
    await assertFails(getDocs(collection(db(STRANGER), "orders")));
    await assertFails(getDocs(collection(db(STRANGER), "disputes")));
    await assertFails(getDocs(collection(db(BUYER), "brandApplications")));
    await assertFails(getDoc(doc(db(STRANGER), "disputes/L1")));
    await assertFails(getDoc(doc(db(BUYER), "brandApplications/A1")));
    await assertFails(getDocs(collection(db(STRANGER, {admin: false}), "orders")));
    await assertFails(getDocs(collection(db(STRANGER, {admin: "true"}), "orders")));
  });
  it("applicant can read their own brand application", async () => {
    await assertSucceeds(getDoc(doc(db(STRANGER), "brandApplications/A1")));
  });
  it("gift giver and recipient can read the gift, others cannot", async () => {
    await assertSucceeds(getDoc(doc(db(BUYER), "gifts/G1")));
    await assertSucceeds(getDoc(doc(db(STRANGER), "gifts/G1")));
    await assertFails(getDoc(doc(db(SELLER), "gifts/G1")));
  });
});

describe("users", () => {
  it("reads only their own profile", async () => {
    await assertSucceeds(getDoc(doc(db(BUYER), "users/buyer1")));
    await assertFails(getDoc(doc(db(STRANGER), "users/buyer1")));
    await assertFails(getDoc(doc(db(), "users/buyer1")));
  });
  it("creates their own profile with profile keys only", async () => {
    await assertSucceeds(setDoc(doc(db(STRANGER), "users/stranger1"), {name: "S", email: "s@x.com", photoUrl: "", createdAt: 1}));
  });
  it("cannot create someone else's profile", async () => {
    await assertFails(setDoc(doc(db(STRANGER), "users/other"), {name: "S"}));
  });
  it("cannot create a profile with payout or other keys", async () => {
    await assertFails(setDoc(doc(db(STRANGER), "users/stranger1"), {name: "S", payout: {upiId: "a@b"}}));
    await assertFails(setDoc(doc(db(STRANGER), "users/stranger1"), {name: "S", deleting: true}));
  });
  it("updates allowed profile keys", async () => {
    await assertSucceeds(updateDoc(doc(db(BUYER), "users/buyer1"), {name: "New name", phone: "+919999999999"}));
  });
  it("cannot set payout on update", async () => {
    await assertFails(updateDoc(doc(db(BUYER), "users/buyer1"), {payout: {method: "upi", upiId: "evil@upi"}}));
    await assertFails(setDoc(doc(db(BUYER), "users/buyer1"), {payout: {upiId: "evil@upi"}}, {merge: true}));
  });
  it("cannot set deleting or other server keys on update", async () => {
    await assertFails(updateDoc(doc(db(BUYER), "users/buyer1"), {deleting: true}));
  });
  it("rejects overlong name or phone", async () => {
    await assertFails(updateDoc(doc(db(BUYER), "users/buyer1"), {name: "x".repeat(101)}));
    await assertFails(updateDoc(doc(db(BUYER), "users/buyer1"), {phone: "1".repeat(21)}));
  });
  it("cannot update someone else's profile", async () => {
    await assertFails(updateDoc(doc(db(STRANGER), "users/buyer1"), {name: "Hacked"}));
  });
  it("cannot write rate-limit meta docs", async () => {
    await assertFails(setDoc(doc(db(BUYER), "users/buyer1/meta/listLimits"), {count: 0}));
  });
});

describe("brandApplications create", () => {
  const app = (uid: string, extra: Record<string, unknown> = {}) => ({
    uid, brandName: "Acme", website: "acme.com", contactName: "Ann", contactEmail: "ann@acme.com",
    phone: "", message: "", status: "PENDING", createdAt: serverTimestamp(), ...extra,
  });
  it("signed-in user can apply as themselves", async () => {
    await assertSucceeds(setDoc(doc(db(BUYER), "brandApplications/new"), app(BUYER)));
  });
  it("cannot apply as someone else, pre-approve, or add keys", async () => {
    await assertFails(setDoc(doc(db(BUYER), "brandApplications/new"), app(STRANGER)));
    await assertFails(setDoc(doc(db(BUYER), "brandApplications/new"), app(BUYER, {status: "APPROVED"})));
    await assertFails(setDoc(doc(db(BUYER), "brandApplications/new"), app(BUYER, {adminUids: [BUYER]})));
    await assertFails(setDoc(doc(db(BUYER), "brandApplications/new"), app(BUYER, {contactEmail: "nope"})));
    await assertFails(setDoc(doc(db(), "brandApplications/new"), app(BUYER)));
  });
  it("cannot update an application", async () => {
    await assertFails(updateDoc(doc(db(STRANGER), "brandApplications/A1"), {status: "APPROVED"}));
  });
});
