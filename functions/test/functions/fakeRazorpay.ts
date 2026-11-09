/**
 * In-memory stand-in for the Razorpay REST API. Tests swap it in for `rzp` in src/razorpay.ts
 * with vi.mock, so nothing touches the network.
 */
import type {RazorpayError as RazorpayErrorType} from "../../src/razorpay";

// The real RazorpayError class, injected by the vi.mock factory in helpers.ts. Importing it here
// would import the mocked module from inside its own factory.
let RazorpayError: typeof RazorpayErrorType;
export function useErrorClass(cls: typeof RazorpayErrorType) {
  RazorpayError = cls;
}

export interface Call {method: string; path: string; body?: any; headers: Record<string, string>}
type Override = (call: Call) => unknown | undefined;

export const fake = {
  calls: [] as Call[],
  orders: new Map<string, {id: string; amount: number; currency: string; notes: Record<string, string>}>(),
  payments: new Map<string, {id: string; order_id: string; amount: number; currency: string; status: string; amount_refunded?: number}>(),
  payouts: [] as {id: string; reference_id: string; status: string; headers?: Record<string, string>}[],
  /** Return a value to answer a call yourself, or throw to fail it. undefined falls through. */
  override: null as Override | null,
  seq: 0,
  reset() {
    this.calls = [];
    this.orders.clear();
    this.payments.clear();
    this.payouts = [];
    this.override = null;
  },
  callsTo(method: string, prefix: string) {
    return this.calls.filter((c) => c.method === method && c.path.startsWith(prefix));
  },
  /** A payment for a Razorpay order, as if the buyer just paid. */
  pay(orderId: string, status = "captured") {
    const order = this.orders.get(orderId);
    if (!order) throw new Error(`no fake order ${orderId}`);
    const id = `pay_${++this.seq}`;
    this.payments.set(id, {id, order_id: orderId, amount: order.amount, currency: order.currency, status});
    return id;
  },
};

const notFound = () => new RazorpayError(404, {error: {description: "not found"}});

export async function fakeRzp<T>(method: string, path: string, body?: any, headers: Record<string, string> = {}): Promise<T> {
  const call = {method, path, body, headers};
  fake.calls.push(call);
  const custom = fake.override?.(call);
  if (custom !== undefined) return custom as T;

  const [route, query = ""] = path.split("?");
  const params = new URLSearchParams(query);
  let m: RegExpMatchArray | null;
  if (method === "POST" && route === "/v1/orders") {
    const id = `order_${++fake.seq}`;
    const order = {id, amount: body.amount, currency: body.currency, notes: body.notes ?? {}};
    fake.orders.set(id, order);
    return order as T;
  }
  if (method === "GET" && (m = route.match(/^\/v1\/orders\/([^/]+)$/))) {
    const order = fake.orders.get(m[1]);
    if (!order) throw notFound();
    return order as T;
  }
  if (method === "GET" && (m = route.match(/^\/v1\/payments\/([^/]+)$/))) {
    const payment = fake.payments.get(m[1]);
    if (!payment) throw notFound();
    return {...payment} as T;
  }
  if (method === "POST" && (m = route.match(/^\/v1\/payments\/([^/]+)\/capture$/))) {
    const payment = fake.payments.get(m[1]);
    if (!payment) throw notFound();
    payment.status = "captured";
    return {...payment} as T;
  }
  if (method === "POST" && (m = route.match(/^\/v1\/payments\/([^/]+)\/refund$/))) {
    const payment = fake.payments.get(m[1]);
    if (!payment) throw notFound();
    if ((payment.amount_refunded ?? 0) >= payment.amount) {
      throw new RazorpayError(400, {error: {description: "The payment has been fully refunded already"}});
    }
    payment.amount_refunded = payment.amount;
    return {id: `rfnd_${++fake.seq}`} as T;
  }
  if (method === "POST" && route === "/v1/payments/validate/vpa") return {success: true, customer_name: "Seller Name"} as T;
  if (method === "POST" && route === "/v1/contacts") return {id: `cont_${++fake.seq}`} as T;
  if (method === "POST" && route === "/v1/fund_accounts") return {id: `fa_${++fake.seq}`} as T;
  if (method === "GET" && route === "/v1/payouts") {
    const ref = params.get("reference_id");
    return {items: fake.payouts.filter((p) => p.reference_id === ref)} as T;
  }
  if (method === "POST" && route === "/v1/payouts") {
    const payout = {id: `pout_${++fake.seq}`, reference_id: body.reference_id, status: "processing", headers};
    fake.payouts.push(payout);
    return payout as T;
  }
  throw new Error(`fakeRzp: unhandled ${method} ${path}`);
}
