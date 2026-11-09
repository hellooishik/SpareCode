import {createHmac, timingSafeEqual} from "node:crypto";
import {RAZORPAY_KEY_ID, RAZORPAY_KEY_SECRET} from "./common";

export class RazorpayError extends Error {
  constructor(readonly status: number, readonly body: {error?: {description?: string}}) {
    super(body?.error?.description ?? `Razorpay request failed (${status})`);
  }
}

export interface RazorpayPayment {
  id: string;
  order_id: string;
  amount: number;
  currency: string;
  status: string;
}

/** Calls the Razorpay REST API. [path] includes the version, e.g. "/v1/orders". */
export async function rzp<T>(method: string, path: string, body?: object, headers: Record<string, string> = {}): Promise<T> {
  const auth = Buffer.from(`${RAZORPAY_KEY_ID.value()}:${RAZORPAY_KEY_SECRET.value()}`).toString("base64");
  const res = await fetch(`https://api.razorpay.com${path}`, {
    method,
    headers: {"Authorization": `Basic ${auth}`, "Content-Type": "application/json", ...headers},
    body: body ? JSON.stringify(body) : undefined,
    signal: AbortSignal.timeout(20_000),
  });
  const json = await res.json().catch(() => ({})) as {error?: {description?: string}};
  if (!res.ok) throw new RazorpayError(res.status, json);
  return json as T;
}

export function hmacHex(secret: string, data: string | Buffer): string {
  return createHmac("sha256", secret).update(data).digest("hex");
}

export function safeEqual(a: string, b: string): boolean {
  const x = Buffer.from(a);
  const y = Buffer.from(b);
  return x.length === y.length && timingSafeEqual(x, y);
}

export const paise = (rupees: number) => rupees * 100;
