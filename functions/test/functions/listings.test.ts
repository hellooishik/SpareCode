import {Timestamp} from "firebase-admin/firestore";
import {beforeEach, describe, expect, it} from "vitest";
import {checkCoupon, codeHashId, createListing, removeListing} from "../../src/listings";
import {
  DAY, HOUR, call, codeHashes, demoCodes, get, listingSecrets, listings, rejectsWith, reset, seedBrand, seedDemoCode,
  seedListing, seedSecret, users,
} from "./helpers";

const SELLER = "seller";

function draft(extra: Record<string, unknown> = {}) {
  return {
    brandId: "swiggy", title: "50% off food", description: "Min order 199", category: "Food", code: "SWIGGY50",
    price: 120, expiresAt: Date.now() + 10 * DAY, proofPath: `proofs/${SELLER}/1.jpg`, declaration: true, ...extra,
  };
}

beforeEach(async () => {
  await reset();
  await seedBrand();
  await seedDemoCode("swiggy", "SWIGGY50");
});

describe("createListing", () => {
  it("creates listing, secret and code hash, and claims the demo code", async () => {
    const res = await call(createListing, draft(), SELLER);
    expect(res.verified).toBe(true);
    const listing = await get(listings.doc(res.listingId));
    expect(listing).toMatchObject({sellerId: SELLER, status: "ACTIVE", price: 120, official: false, isTest: false});
    expect(await get(listingSecrets.doc(res.listingId))).toMatchObject({code: "SWIGGY50", sellerId: SELLER});
    expect(await get(codeHashes.doc(codeHashId("swiggy", "SWIGGY50")))).toMatchObject({listingId: res.listingId});
    expect(await get(demoCodes.doc(codeHashId("swiggy", "SWIGGY50")))).toMatchObject({used: true, usedBy: SELLER});
  });

  it("requires sign-in", async () => {
    await rejectsWith(call(createListing, draft()), "unauthenticated");
  });

  it("rejects expiry under 72 hours", async () => {
    await rejectsWith(call(createListing, draft({expiresAt: Date.now() + 71 * HOUR}), SELLER),
      "invalid-argument", "at least another 3 days");
    expect((await listings.get()).size).toBe(0);
  });

  it("accepts expiry just over 72 hours", async () => {
    await call(createListing, draft({expiresAt: Date.now() + 72 * HOUR + 60_000}), SELLER);
  });

  it("rejects expiry in the past or more than two years out", async () => {
    await rejectsWith(call(createListing, draft({expiresAt: Date.now() - DAY}), SELLER), "invalid-argument");
    await rejectsWith(call(createListing, draft({expiresAt: Date.now() + 3 * 365 * DAY}), SELLER), "invalid-argument");
  });

  it("rejects bad prices", async () => {
    for (const price of [0, -5, 1.5, 100_001, "abc"]) {
      await rejectsWith(call(createListing, draft({price}), SELLER), "invalid-argument", "Price");
    }
  });

  it("rejects a proof path outside the seller's folder and a missing declaration", async () => {
    await rejectsWith(call(createListing, draft({proofPath: "proofs/someoneelse/1.jpg"}), SELLER), "invalid-argument");
    await rejectsWith(call(createListing, draft({declaration: false}), SELLER), "invalid-argument");
  });

  it("rejects a code already listed (second seller)", async () => {
    await call(createListing, draft(), SELLER);
    await rejectsWith(call(createListing, draft({proofPath: "proofs/seller2/1.jpg"}), "seller2"),
      "invalid-argument", "fake or already used");
    expect((await listings.get()).size).toBe(1);
  });

  it("rejects a duplicate code hash even if the code is otherwise genuine, ignoring case and spaces", async () => {
    await codeHashes.doc(codeHashId("swiggy", "SWIGGY50")).set({listingId: "old"});
    await rejectsWith(call(createListing, draft({code: "swiggy 50"}), SELLER), "already-exists");
    await rejectsWith(call(createListing, draft(), SELLER), "already-exists");
    expect((await listings.get()).size).toBe(0);
    // The failed transaction must not have claimed the demo code.
    expect(await get(demoCodes.doc(codeHashId("swiggy", "SWIGGY50")))).toMatchObject({used: false});
  });

  it("rejects codes not in the demo registry for non-API brands", async () => {
    await rejectsWith(call(createListing, draft({code: "MADEUP99"}), SELLER), "invalid-argument", "fake");
  });

  it("rejects an unknown brand", async () => {
    await rejectsWith(call(createListing, draft({brandId: "nope"}), SELLER), "not-found");
  });

  it("is rate limited to 30 per hour", async () => {
    await users.doc(SELLER).collection("meta").doc("listLimits")
      .set({count: 30, windowStart: Timestamp.fromMillis(Date.now() - 10 * 60_000)});
    await rejectsWith(call(createListing, draft(), SELLER), "resource-exhausted");
  });

  it("rate limit window resets after an hour", async () => {
    await users.doc(SELLER).collection("meta").doc("listLimits")
      .set({count: 30, windowStart: Timestamp.fromMillis(Date.now() - 2 * HOUR)});
    await call(createListing, draft(), SELLER);
    expect(await get(users.doc(SELLER).collection("meta").doc("listLimits"))).toMatchObject({count: 1});
  });

  it("brand admins list as official under the brand name", async () => {
    await seedBrand("swiggy", {adminUids: [SELLER]});
    const {listingId} = await call(createListing, draft(), SELLER);
    expect(await get(listings.doc(listingId))).toMatchObject({official: true, sellerName: "Swiggy"});
  });
});

describe("removeListing", () => {
  it("seller removes an ACTIVE listing and frees the code hash, keeping the secret", async () => {
    await seedListing("L1");
    await seedSecret("L1", "swiggy", "CODE1");
    await call(removeListing, {listingId: "L1"}, SELLER);
    expect(await get(listings.doc("L1"))).toMatchObject({status: "REMOVED"});
    expect((await codeHashes.doc(codeHashId("swiggy", "CODE1")).get()).exists).toBe(false);
    expect((await listingSecrets.doc("L1").get()).exists).toBe(true);
  });

  it("other users get not-found, reserved listings can't be removed", async () => {
    await seedListing("L1");
    await rejectsWith(call(removeListing, {listingId: "L1"}, "intruder"), "not-found");
    await seedListing("L2", {status: "RESERVED"});
    await rejectsWith(call(removeListing, {listingId: "L2"}, SELLER), "failed-precondition");
  });
});

describe("checkCoupon", () => {
  it("passes a fresh genuine code and flags duplicates and short expiry", async () => {
    const ok = await call(checkCoupon, {brandId: "swiggy", code: "SWIGGY50", expiresAt: Date.now() + 5 * DAY}, SELLER);
    expect(ok.ok).toBe(true);
    await codeHashes.doc(codeHashId("swiggy", "SWIGGY50")).set({listingId: "x"});
    const dup = await call(checkCoupon, {brandId: "swiggy", code: "SWIGGY50", expiresAt: Date.now() + DAY}, SELLER);
    expect(dup.ok).toBe(false);
    const status = Object.fromEntries(dup.checks.map((c: any) => [c.id, c.status]));
    expect(status).toMatchObject({duplicate: "fail", expiry: "fail", format: "pass"});
  });
});
