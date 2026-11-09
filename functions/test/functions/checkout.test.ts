import {Timestamp} from "firebase-admin/firestore";
import {beforeEach, describe, expect, it} from "vitest";
import {confirmPayment, fulfil, startCheckout} from "../../src/payments";
import {hmacHex} from "../../src/razorpay";
import {
  DAY, HOUR, call, fake, get, listings, orders, rejectsWith, reset, seedListing, seedOrder, seedUser, users,
} from "./helpers";

const BUYER = "buyer";
const SELLER = "seller";

beforeEach(async () => {
  await reset();
  await seedUser(SELLER);
  await seedUser(BUYER);
  await seedListing("L1");
});

const sign = (orderId: string, paymentId: string) => hmacHex(process.env.RAZORPAY_KEY_SECRET!, `${orderId}|${paymentId}`);

describe("startCheckout", () => {
  it("reserves the listing and returns a Razorpay order in paise", async () => {
    const res = await call(startCheckout, {listingId: "L1"}, BUYER);
    expect(res).toMatchObject({amount: 10_000, currency: "INR", keyId: "rzp_test_key"});
    expect(fake.orders.get(res.razorpayOrderId)?.notes).toEqual({listingId: "L1", buyerId: BUYER});
    const listing = await get(listings.doc("L1"));
    expect(listing).toMatchObject({status: "RESERVED", reservedBy: BUYER, razorpayOrderId: res.razorpayOrderId});
    expect(listing!.reservedUntil.toMillis()).toBeGreaterThan(Date.now());
  });

  it("returns the existing order to the same buyer without a new Razorpay order", async () => {
    const first = await call(startCheckout, {listingId: "L1"}, BUYER);
    const second = await call(startCheckout, {listingId: "L1"}, BUYER);
    expect(second.razorpayOrderId).toBe(first.razorpayOrderId);
    expect(fake.callsTo("POST", "/v1/orders")).toHaveLength(1);
  });

  it("refuses another buyer while reserved", async () => {
    await call(startCheckout, {listingId: "L1"}, BUYER);
    await rejectsWith(call(startCheckout, {listingId: "L1"}, "buyer2"), "failed-precondition", "Someone else");
  });

  it("lets another buyer in once the reservation has lapsed", async () => {
    await seedListing("L1", {status: "RESERVED", reservedBy: "old", reservedUntil: Timestamp.fromMillis(Date.now() - 1000),
      razorpayOrderId: "order_old"});
    const res = await call(startCheckout, {listingId: "L1"}, BUYER);
    expect(await get(listings.doc("L1"))).toMatchObject({reservedBy: BUYER, razorpayOrderId: res.razorpayOrderId});
  });

  it("caps a buyer at 3 live reservations", async () => {
    const until = Timestamp.fromMillis(Date.now() + 5 * 60_000);
    for (const id of ["R1", "R2", "R3"]) {
      await seedListing(id, {status: "RESERVED", reservedBy: BUYER, reservedUntil: until, razorpayOrderId: `o_${id}`});
    }
    await rejectsWith(call(startCheckout, {listingId: "L1"}, BUYER), "resource-exhausted");
    expect(fake.callsTo("POST", "/v1/orders")).toHaveLength(0);
    expect(await get(listings.doc("L1"))).toMatchObject({status: "ACTIVE"});
  });

  it("does not count lapsed reservations toward the cap", async () => {
    const lapsed = Timestamp.fromMillis(Date.now() - 1000);
    for (const id of ["R1", "R2", "R3"]) {
      await seedListing(id, {status: "RESERVED", reservedBy: BUYER, reservedUntil: lapsed, razorpayOrderId: `o_${id}`});
    }
    await call(startCheckout, {listingId: "L1"}, BUYER);
  });

  it("refuses coupons expiring before the hold ends", async () => {
    await seedListing("L1", {expiresAt: Timestamp.fromMillis(Date.now() + 48 * HOUR)});
    await rejectsWith(call(startCheckout, {listingId: "L1"}, BUYER), "failed-precondition", "expires too soon");
    expect(fake.callsTo("POST", "/v1/orders")).toHaveLength(0);
  });

  it("refuses expired, sold and own listings", async () => {
    await seedListing("E", {expiresAt: Timestamp.fromMillis(Date.now() - 1000)});
    await rejectsWith(call(startCheckout, {listingId: "E"}, BUYER), "failed-precondition", "expired");
    await seedListing("S", {status: "SOLD"});
    await rejectsWith(call(startCheckout, {listingId: "S"}, BUYER), "failed-precondition");
    await rejectsWith(call(startCheckout, {listingId: "L1"}, SELLER), "failed-precondition", "your own");
    await rejectsWith(call(startCheckout, {listingId: "missing"}, BUYER), "not-found");
  });

  it("refuses a listing whose seller is deleting their account", async () => {
    await seedUser(SELLER, {deleting: true, deletingAt: Timestamp.now()});
    await rejectsWith(call(startCheckout, {listingId: "L1"}, BUYER), "failed-precondition", "no longer available");
    expect(await get(listings.doc("L1"))).toMatchObject({status: "ACTIVE", reservedBy: null});
  });

  it("ignores a stale deleting flag", async () => {
    await seedUser(SELLER, {deleting: true, deletingAt: Timestamp.fromMillis(Date.now() - 2 * HOUR)});
    await call(startCheckout, {listingId: "L1"}, BUYER);
  });

  it("is rate limited", async () => {
    await users.doc(BUYER).collection("meta").doc("checkoutLimits").set({count: 20, windowStart: Timestamp.now()});
    await rejectsWith(call(startCheckout, {listingId: "L1"}, BUYER), "resource-exhausted");
  });
});

describe("confirmPayment / fulfil", () => {
  async function checkoutAndPay(status = "captured") {
    const {razorpayOrderId} = await call(startCheckout, {listingId: "L1"}, BUYER);
    const paymentId = fake.pay(razorpayOrderId, status);
    const args = {razorpayOrderId, razorpayPaymentId: paymentId, razorpaySignature: sign(razorpayOrderId, paymentId)};
    return {razorpayOrderId, paymentId, args};
  }

  it("creates a HELD order with the platform fee and marks the listing SOLD", async () => {
    const {args, paymentId} = await checkoutAndPay();
    const res = await call(confirmPayment, args, BUYER);
    expect(res.orderId).toBe("L1");
    const order = await get(orders.doc("L1"));
    expect(order).toMatchObject({buyerId: BUYER, sellerId: SELLER, price: 100, platformFee: 10, sellerAmount: 90,
      status: "HELD", payoutStatus: "held", paymentId});
    expect(order!.releaseAt.toMillis() - order!.createdAt.toMillis()).toBe(48 * HOUR);
    expect(await get(listings.doc("L1"))).toMatchObject({status: "SOLD", buyerId: BUYER, reservedBy: null});
  });

  it("is idempotent: called twice gives one order and no refund", async () => {
    const {args} = await checkoutAndPay();
    const a = await call(confirmPayment, args, BUYER);
    const b = await call(confirmPayment, args, BUYER);
    expect(a).toEqual(b);
    expect((await orders.get()).size).toBe(1);
    expect(fake.callsTo("POST", "/v1/payments/")).toHaveLength(0);
  });

  it("is idempotent under concurrent app + webhook calls", async () => {
    const {razorpayOrderId, paymentId} = await checkoutAndPay();
    const results = await Promise.allSettled([
      fulfil("L1", BUYER, razorpayOrderId, paymentId),
      fulfil("L1", BUYER, razorpayOrderId, paymentId),
      fulfil("L1", BUYER, razorpayOrderId, paymentId),
    ]);
    expect(results.every((r) => r.status === "fulfilled")).toBe(true);
    expect((await orders.get()).size).toBe(1);
    expect(fake.calls.filter((c) => c.path.endsWith("/refund"))).toHaveLength(0);
  });

  it("captures an authorized payment", async () => {
    const {args, paymentId} = await checkoutAndPay("authorized");
    await call(confirmPayment, args, BUYER);
    expect(fake.callsTo("POST", `/v1/payments/${paymentId}/capture`)).toHaveLength(1);
  });

  it("rejects a bad signature", async () => {
    const {args} = await checkoutAndPay();
    await rejectsWith(call(confirmPayment, {...args, razorpaySignature: "0".repeat(64)}, BUYER), "permission-denied");
    expect((await orders.get()).size).toBe(0);
  });

  it("rejects a payment for someone else's Razorpay order", async () => {
    const {args} = await checkoutAndPay();
    await rejectsWith(call(confirmPayment, args, "intruder"), "permission-denied");
  });

  it("rejects a payment that isn't captured or authorized", async () => {
    const {args} = await checkoutAndPay("failed");
    await rejectsWith(call(confirmPayment, args, BUYER), "failed-precondition", "not completed");
  });

  it("refunds a second payer when the coupon already went to someone else", async () => {
    await seedOrder("L1", {buyerId: "buyer2", paymentId: "pay_other"});
    const {args, paymentId} = await checkoutAndPay();
    await rejectsWith(call(confirmPayment, args, BUYER), "failed-precondition", "refunded");
    expect(fake.callsTo("POST", `/v1/payments/${paymentId}/refund`)).toHaveLength(1);
    expect(await get(orders.doc("L1"))).toMatchObject({buyerId: "buyer2"});
  });

  it("refunds when the paid amount doesn't match the listing price", async () => {
    const {razorpayOrderId, paymentId} = await checkoutAndPay();
    fake.payments.get(paymentId)!.amount = 100;
    await rejectsWith(fulfil("L1", BUYER, razorpayOrderId, paymentId), "failed-precondition");
    expect(fake.callsTo("POST", `/v1/payments/${paymentId}/refund`)).toHaveLength(1);
    expect((await orders.get()).size).toBe(0);
  });

  it("still sells after the reservation lapsed if nobody else took it", async () => {
    const {razorpayOrderId, paymentId} = await checkoutAndPay();
    await listings.doc("L1").update({reservedUntil: Timestamp.fromMillis(Date.now() - 1000)});
    await fulfil("L1", BUYER, razorpayOrderId, paymentId);
    expect((await orders.get()).size).toBe(1);
  });

  it("refunds a late payment when another buyer has since reserved the listing", async () => {
    const {razorpayOrderId, paymentId} = await checkoutAndPay();
    await listings.doc("L1").update({reservedBy: "buyer2", razorpayOrderId: "order_other",
      reservedUntil: Timestamp.fromMillis(Date.now() + 5 * 60_000)});
    await rejectsWith(fulfil("L1", BUYER, razorpayOrderId, paymentId), "failed-precondition");
    expect(fake.callsTo("POST", `/v1/payments/${paymentId}/refund`)).toHaveLength(1);
  });

  it("listing data is unchanged by a refused confirm", async () => {
    await seedListing("L1", {expiresAt: Timestamp.fromMillis(Date.now() + 10 * DAY)});
    const {args} = await checkoutAndPay();
    await rejectsWith(call(confirmPayment, {...args, razorpaySignature: "bad"}, BUYER), "permission-denied");
    expect(await get(listings.doc("L1"))).toMatchObject({status: "RESERVED"});
  });
});
