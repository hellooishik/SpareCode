import {Timestamp} from "firebase-admin/firestore";
import {beforeEach, describe, expect, it} from "vitest";
import {confirmOrder, disputeOrder, resolveDispute} from "../../src/payments";
import {payoutToSeller} from "../../src/payouts";
import {RazorpayError} from "../../src/razorpay";
import {
  brands, call, db, fake, get, orders, rejectsWith, reset, seedBrand, seedListing, seedOrder, seedUser, upiPayout,
} from "./helpers";

const BUYER = "buyer";
const SELLER = "seller";
const ADMIN = {admin: true};
const disputes = db.collection("disputes");

beforeEach(async () => {
  await reset();
  await seedUser(SELLER, {payout: upiPayout()});
  await seedUser(BUYER);
  await seedListing("L1", {status: "SOLD", buyerId: BUYER});
  await seedOrder("L1");
  fake.payments.set("pay_seed", {id: "pay_seed", order_id: "order_seed", amount: 10_000, currency: "INR", status: "captured"});
});

const refundCalls = () => fake.calls.filter((c) => c.method === "POST" && c.path.endsWith("/refund"));
const payoutPosts = () => fake.callsTo("POST", "/v1/payouts");

describe("confirmOrder → payoutToSeller", () => {
  it("releases the order and pays the seller's share with an attempt-scoped idempotency key", async () => {
    await call(confirmOrder, {orderId: "L1"}, BUYER);
    const order = await get(orders.doc("L1"));
    expect(order).toMatchObject({status: "RELEASED", payoutStatus: "processing"});
    expect(order!.payoutId).toMatch(/^pout_/);
    const [post] = payoutPosts();
    expect(post.body).toMatchObject({amount: 9_000, fund_account_id: "fa_x", reference_id: "L1", mode: "UPI"});
    expect(post.headers["X-Payout-Idempotency"]).toBe("L1-1");
  });

  it("only the buyer can confirm, and only while HELD and inside the hold", async () => {
    await rejectsWith(call(confirmOrder, {orderId: "L1"}, SELLER), "not-found");
    await seedOrder("L2", {releaseAt: Timestamp.fromMillis(Date.now() - 1000)});
    await rejectsWith(call(confirmOrder, {orderId: "L2"}, BUYER), "failed-precondition");
    await seedOrder("L3", {status: "DISPUTED"});
    await rejectsWith(call(confirmOrder, {orderId: "L3"}, BUYER), "failed-precondition");
    expect(payoutPosts()).toHaveLength(0);
  });

  it("confirming twice pays once", async () => {
    await call(confirmOrder, {orderId: "L1"}, BUYER);
    await rejectsWith(call(confirmOrder, {orderId: "L1"}, BUYER), "failed-precondition");
    await payoutToSeller("L1");
    expect(payoutPosts()).toHaveLength(1);
  });

  it("adopts an existing live payout found by reference_id instead of paying again", async () => {
    fake.payouts.push({id: "pout_old", reference_id: "L1", status: "processed"});
    await call(confirmOrder, {orderId: "L1"}, BUYER);
    expect(payoutPosts()).toHaveLength(0);
    expect(await get(orders.doc("L1"))).toMatchObject({payoutId: "pout_old", payoutStatus: "paid"});
  });

  it("ignores dead payouts for the same reference and pays afresh", async () => {
    fake.payouts.push({id: "pout_dead", reference_id: "L1", status: "reversed"});
    await call(confirmOrder, {orderId: "L1"}, BUYER);
    expect(payoutPosts()).toHaveLength(1);
    expect((await get(orders.doc("L1")))!.payoutId).not.toBe("pout_dead");
  });

  it("a definite (4xx) failure marks FAILED, clears payoutId and uses up the attempt", async () => {
    fake.override = (c) => {
      if (c.method === "POST" && c.path === "/v1/payouts") throw new RazorpayError(400, {error: {description: "bad vpa"}});
    };
    await call(confirmOrder, {orderId: "L1"}, BUYER);
    expect(await get(orders.doc("L1"))).toMatchObject({payoutStatus: "failed", payoutId: null, payoutAttempts: 1});

    // The retry uses the next idempotency key.
    fake.override = null;
    await payoutToSeller("L1");
    expect(payoutPosts().at(-1)!.headers["X-Payout-Idempotency"]).toBe("L1-2");
    expect(await get(orders.doc("L1"))).toMatchObject({payoutStatus: "processing", payoutAttempts: 1});
  });

  it("an uncertain (5xx / network) failure keeps the same idempotency key for the retry", async () => {
    fake.override = (c) => {
      if (c.method === "POST" && c.path === "/v1/payouts") throw new RazorpayError(503, {});
    };
    await call(confirmOrder, {orderId: "L1"}, BUYER);
    const order = await get(orders.doc("L1"));
    expect(order).toMatchObject({payoutStatus: "failed", payoutId: null});
    expect(order!.payoutAttempts).toBeUndefined();
    fake.override = null;
    await payoutToSeller("L1");
    expect(payoutPosts().at(-1)!.headers["X-Payout-Idempotency"]).toBe("L1-1");
  });

  it("a payout created already dead counts as a definite failure", async () => {
    fake.override = (c) => (c.method === "POST" && c.path === "/v1/payouts" ? {id: "pout_r", status: "rejected"} : undefined);
    await call(confirmOrder, {orderId: "L1"}, BUYER);
    expect(await get(orders.doc("L1"))).toMatchObject({payoutStatus: "failed", payoutId: null, payoutAttempts: 1});
  });

  it("waits for a UPI ID when the seller has none", async () => {
    await seedUser(SELLER);
    await call(confirmOrder, {orderId: "L1"}, BUYER);
    expect(await get(orders.doc("L1"))).toMatchObject({status: "RELEASED", payoutStatus: "awaiting_upi"});
    expect(payoutPosts()).toHaveLength(0);
  });

  it("creates a fund account when the UPI ID changed since the last one", async () => {
    await seedUser(SELLER, {payout: {...upiPayout("new@okicici"), fundAccountUpi: "seller@okaxis"}});
    await call(confirmOrder, {orderId: "L1"}, BUYER);
    expect(fake.callsTo("POST", "/v1/fund_accounts")).toHaveLength(1);
    expect(fake.callsTo("POST", "/v1/contacts")).toHaveLength(0);
    expect(payoutPosts()[0].body.fund_account_id).toMatch(/^fa_\d/);
  });

  it("pays the brand, not the placeholder seller, for official listings", async () => {
    await seedBrand("swiggy", {payout: upiPayout("brand@okhdfc")});
    await seedListing("L1", {status: "SOLD", official: true, sellerId: "brand:swiggy"});
    await seedOrder("L1", {sellerId: "brand:swiggy"});
    await call(confirmOrder, {orderId: "L1"}, BUYER);
    expect(payoutPosts()).toHaveLength(1);
    expect((await get(brands.doc("swiggy")))!.payout.upiId).toBe("brand@okhdfc");
  });
});

describe("disputeOrder", () => {
  it("buyer disputes a HELD order: order DISPUTED, dispute record OPEN", async () => {
    await call(disputeOrder, {orderId: "L1", reason: "Code didn't work"}, BUYER);
    expect(await get(orders.doc("L1"))).toMatchObject({status: "DISPUTED", disputeReason: "Code didn't work"});
    expect(await get(disputes.doc("L1"))).toMatchObject({status: "OPEN", buyerId: BUYER, sellerId: SELLER});
  });

  it("rejects short reasons, non-buyers and orders past the hold", async () => {
    await rejectsWith(call(disputeOrder, {orderId: "L1", reason: "bad"}, BUYER), "invalid-argument");
    await rejectsWith(call(disputeOrder, {orderId: "L1", reason: "Code didn't work"}, SELLER), "not-found");
    await seedOrder("L2", {releaseAt: Timestamp.fromMillis(Date.now() - 1000)});
    await rejectsWith(call(disputeOrder, {orderId: "L2", reason: "Code didn't work"}, BUYER), "failed-precondition");
  });

  it("a confirmed order can no longer be disputed", async () => {
    await call(confirmOrder, {orderId: "L1"}, BUYER);
    await rejectsWith(call(disputeOrder, {orderId: "L1", reason: "Code didn't work"}, BUYER), "failed-precondition");
  });
});

describe("resolveDispute", () => {
  beforeEach(async () => {
    await call(disputeOrder, {orderId: "L1", reason: "Code didn't work"}, BUYER);
  });

  it("is admin only", async () => {
    await rejectsWith(call(resolveDispute, {orderId: "L1", refund: true}, BUYER), "permission-denied");
    await rejectsWith(call(resolveDispute, {orderId: "L1", refund: true}, "x", {admin: "true"}), "permission-denied");
    await rejectsWith(call(resolveDispute, {orderId: "L1", refund: true}), "unauthenticated");
  });

  it("refund: stores refundId, marks REFUNDED and resolves the dispute", async () => {
    await call(resolveDispute, {orderId: "L1", refund: true}, "admin1", ADMIN);
    const order = await get(orders.doc("L1"));
    expect(order).toMatchObject({status: "REFUNDED", payoutStatus: "refunded"});
    expect(order!.refundId).toMatch(/^rfnd_/);
    expect(refundCalls()).toHaveLength(1);
    expect(await get(disputes.doc("L1"))).toMatchObject({status: "RESOLVED"});
  });

  it("never refunds twice: a second resolve is refused", async () => {
    await call(resolveDispute, {orderId: "L1", refund: true}, "admin1", ADMIN);
    await rejectsWith(call(resolveDispute, {orderId: "L1", refund: true}, "admin1", ADMIN), "failed-precondition");
    expect(refundCalls()).toHaveLength(1);
  });

  it("concurrent resolves (double tap) move money once", async () => {
    const results = await Promise.allSettled([
      call(resolveDispute, {orderId: "L1", refund: true}, "admin1", ADMIN),
      call(resolveDispute, {orderId: "L1", refund: true}, "admin2", ADMIN),
    ]);
    expect(results.filter((r) => r.status === "fulfilled")).toHaveLength(1);
    expect(refundCalls()).toHaveLength(1);
  });

  it("skips the refund call when Razorpay shows the payment already refunded", async () => {
    fake.payments.get("pay_seed")!.amount_refunded = 10_000;
    await call(resolveDispute, {orderId: "L1", refund: true}, "admin1", ADMIN);
    expect(refundCalls()).toHaveLength(0);
    expect(await get(orders.doc("L1"))).toMatchObject({status: "REFUNDED", refundId: "already-refunded:pay_seed"});
  });

  it("a retry after a crash past the refund reuses refundId and doesn't refund again", async () => {
    await orders.doc("L1").update({refundId: "rfnd_earlier"});
    await call(resolveDispute, {orderId: "L1", refund: true}, "admin1", ADMIN);
    expect(refundCalls()).toHaveLength(0);
    expect(await get(orders.doc("L1"))).toMatchObject({status: "REFUNDED", refundId: "rfnd_earlier"});
  });

  it("release is refused once a refund has gone out", async () => {
    await orders.doc("L1").update({refundId: "rfnd_earlier"});
    await rejectsWith(call(resolveDispute, {orderId: "L1", refund: false}, "admin1", ADMIN), "failed-precondition", "refunded");
    expect(payoutPosts()).toHaveLength(0);
    expect(await get(orders.doc("L1"))).toMatchObject({status: "DISPUTED"});
  });

  it("release: order RELEASED and seller paid", async () => {
    await call(resolveDispute, {orderId: "L1", refund: false}, "admin1", ADMIN);
    expect(await get(orders.doc("L1"))).toMatchObject({status: "RELEASED", payoutStatus: "processing"});
    expect(payoutPosts()).toHaveLength(1);
    expect(refundCalls()).toHaveLength(0);
  });

  it("a failed refund hands the dispute back for retry", async () => {
    fake.override = (c) => {
      if (c.path.endsWith("/refund")) throw new RazorpayError(502, {});
    };
    await expect(call(resolveDispute, {orderId: "L1", refund: true}, "admin1", ADMIN)).rejects.toBeInstanceOf(RazorpayError);
    const order = await get(orders.doc("L1"));
    expect(order).toMatchObject({status: "DISPUTED"});
    expect(order!.refundId).toBeUndefined();
    fake.override = null;
    await call(resolveDispute, {orderId: "L1", refund: true}, "admin1", ADMIN);
    expect(await get(orders.doc("L1"))).toMatchObject({status: "REFUNDED"});
  });


  it("release after a refund that timed out (but went through at Razorpay) is refused", async () => {
    // The refund reaches Razorpay, but the response is lost (e.g. a 504), so refundId is never stored
    // and the order goes back to DISPUTED. The release path only checks order.refundId, not Razorpay.
    fake.override = (c) => {
      if (c.path.endsWith("/refund")) {
        fake.payments.get("pay_seed")!.amount_refunded = 10_000;
        throw new RazorpayError(504, {});
      }
    };
    await expect(call(resolveDispute, {orderId: "L1", refund: true}, "admin1", ADMIN)).rejects.toBeInstanceOf(RazorpayError);
    fake.override = null;
    expect(fake.payments.get("pay_seed")!.amount_refunded).toBe(10_000);
    // Expected: refused, because the buyer already has their money back.
    await rejectsWith(call(resolveDispute, {orderId: "L1", refund: false}, "admin1", ADMIN), "failed-precondition");
    expect(payoutPosts()).toHaveLength(0);
  });

  it("a stale RESOLVING claim can be re-taken, a fresh one cannot", async () => {
    await orders.doc("L1").update({status: "RESOLVING", resolvingAt: Timestamp.fromMillis(Date.now() - 60_000)});
    await rejectsWith(call(resolveDispute, {orderId: "L1", refund: true}, "admin1", ADMIN), "failed-precondition");
    await orders.doc("L1").update({resolvingAt: Timestamp.fromMillis(Date.now() - 11 * 60_000)});
    await call(resolveDispute, {orderId: "L1", refund: true}, "admin1", ADMIN);
    expect(await get(orders.doc("L1"))).toMatchObject({status: "REFUNDED"});
    expect(refundCalls()).toHaveLength(1);
  });

  it("a stale RESOLVING claim that already refunded can't be released", async () => {
    await orders.doc("L1").update({status: "RESOLVING", refundId: "rfnd_earlier",
      resolvingAt: Timestamp.fromMillis(Date.now() - 11 * 60_000)});
    await rejectsWith(call(resolveDispute, {orderId: "L1", refund: false}, "admin1", ADMIN), "failed-precondition");
    expect(payoutPosts()).toHaveLength(0);
  });

  it("refuses orders that aren't disputed", async () => {
    await seedOrder("L2");
    await rejectsWith(call(resolveDispute, {orderId: "L2", refund: true}, "admin1", ADMIN), "failed-precondition");
    await rejectsWith(call(resolveDispute, {orderId: "nope", refund: true}, "admin1", ADMIN), "not-found");
  });
});
