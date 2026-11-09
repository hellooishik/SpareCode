// Runs before every test file. Params read process.env outside the Functions runtime.
process.env.GCLOUD_PROJECT ??= "demo-sparecode";
// Stops the Admin SDK probing the GCE metadata server for a project ID (slow off-cloud).
process.env.GOOGLE_CLOUD_PROJECT ??= process.env.GCLOUD_PROJECT;
process.env.METADATA_SERVER_DETECTION ??= "none";
process.env.FIREBASE_CONFIG ??= JSON.stringify({projectId: process.env.GCLOUD_PROJECT});
process.env.RAZORPAY_KEY_ID ??= "rzp_test_key";
process.env.RAZORPAY_KEY_SECRET ??= "test_secret";
process.env.RAZORPAY_WEBHOOK_SECRET ??= "test_webhook_secret";
process.env.RAZORPAYX_ACCOUNT_NUMBER ??= "0000111122223333";
process.env.BRAND_API_KEYS ??= "{}";
process.env.PLATFORM_FEE_PERCENT ??= "10";

if (!process.env.FIRESTORE_EMULATOR_HOST) {
  throw new Error("Run tests under the emulator: npm run test (from the repo root, see TESTING.md)");
}

// Cloud Functions tests never reach Razorpay: rzp() is swapped for an in-memory fake.
// (Rules tests don't import src/, so this does nothing for them.)
import {vi} from "vitest";
vi.mock("../src/razorpay", async (importOriginal) => {
  const actual = await importOriginal<typeof import("../src/razorpay")>();
  const {fakeRzp, useErrorClass} = await import("./functions/fakeRazorpay");
  useErrorClass(actual.RazorpayError);
  return {...actual, rzp: fakeRzp};
});
