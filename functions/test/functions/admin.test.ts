import {beforeEach, describe, expect, it} from "vitest";
import {adminCreateListing, adminPurgeTestListings, adminRemoveListing} from "../../src/admin";
import {codeHashId} from "../../src/listings";
import {
  DAY, HOUR, call, codeHashes, get, listingSecrets, listings, rejectsWith, reset, seedBrand, seedListing, seedSecret,
} from "./helpers";

const ADMIN = {admin: true};

beforeEach(async () => {
  await reset();
  await seedBrand();
});

const input = (extra: Record<string, unknown> = {}) =>
  ({brandId: "swiggy", title: "Flat 100 off", code: "OFFICIAL1", price: 80, expiresAt: Date.now() + 10 * DAY, ...extra});

describe("adminCreateListing", () => {
  it("requires the admin claim", async () => {
    await rejectsWith(call(adminCreateListing, input(), "user1"), "permission-denied");
    await rejectsWith(call(adminCreateListing, input(), "user1", {admin: false}), "permission-denied");
    await rejectsWith(call(adminCreateListing, input()), "unauthenticated");
    expect((await listings.get()).size).toBe(0);
  });

  it("creates an official listing owned by the brand placeholder", async () => {
    const {listingId} = await call(adminCreateListing, input({isTest: true}), "admin1", ADMIN);
    expect(await get(listings.doc(listingId))).toMatchObject({
      sellerId: "brand:swiggy", official: true, isTest: true, status: "ACTIVE", category: "Food", price: 80,
    });
    expect(await get(listingSecrets.doc(listingId))).toMatchObject({code: "OFFICIAL1"});
    expect((await codeHashes.doc(codeHashId("swiggy", "OFFICIAL1")).get()).exists).toBe(true);
  });

  it("applies the same price/expiry and duplicate rules as sellers", async () => {
    await rejectsWith(call(adminCreateListing, input({expiresAt: Date.now() + 24 * HOUR}), "admin1", ADMIN), "invalid-argument");
    await call(adminCreateListing, input(), "admin1", ADMIN);
    await rejectsWith(call(adminCreateListing, input(), "admin1", ADMIN), "already-exists");
  });
});

describe("adminPurgeTestListings", () => {
  beforeEach(async () => {
    await seedListing("T1", {isTest: true});
    await seedSecret("T1", "swiggy", "T1CODE");
    await seedListing("T2", {isTest: true});
    await seedSecret("T2", "swiggy", "T2CODE");
    await seedListing("TR", {isTest: true, status: "RESERVED"});
    await seedListing("TS", {isTest: true, status: "SOLD"});
    await seedListing("REAL", {isTest: false});
    await seedSecret("REAL", "swiggy", "REALCODE");
  });

  it("requires the admin claim", async () => {
    await rejectsWith(call(adminPurgeTestListings, {}, "user1"), "permission-denied");
    expect(await get(listings.doc("T1"))).toMatchObject({status: "ACTIVE"});
  });

  it("removes only ACTIVE test listings and frees their code hashes", async () => {
    const res = await call(adminPurgeTestListings, {}, "admin1", ADMIN);
    expect(res).toEqual({removed: 2});
    const status = async (id: string) => (await get(listings.doc(id)))!.status;
    expect(await status("T1")).toBe("REMOVED");
    expect(await status("T2")).toBe("REMOVED");
    expect(await status("TR")).toBe("RESERVED");
    expect(await status("TS")).toBe("SOLD");
    expect(await status("REAL")).toBe("ACTIVE");
    expect((await codeHashes.doc(codeHashId("swiggy", "T1CODE")).get()).exists).toBe(false);
    expect((await codeHashes.doc(codeHashId("swiggy", "REALCODE")).get()).exists).toBe(true);
    // Secrets are kept so the seller can still see their code.
    expect((await listingSecrets.doc("T1").get()).exists).toBe(true);
  });

  it("returns 0 when there is nothing to purge", async () => {
    await call(adminPurgeTestListings, {}, "admin1", ADMIN);
    expect(await call(adminPurgeTestListings, {}, "admin1", ADMIN)).toEqual({removed: 0});
  });
});

describe("adminRemoveListing", () => {
  it("removes any seller's ACTIVE listing, admin only", async () => {
    await seedListing("REAL");
    await rejectsWith(call(adminRemoveListing, {listingId: "REAL"}, "user1"), "permission-denied");
    await call(adminRemoveListing, {listingId: "REAL"}, "admin1", ADMIN);
    expect(await get(listings.doc("REAL"))).toMatchObject({status: "REMOVED"});
  });
});
