# Testing

## Run

Backend (needs Java for the emulators and the `firebase` CLI on PATH):

```sh
npm --prefix functions test                 # rules + functions, one emulator session
```

One suite only, from the repo root:

```sh
firebase emulators:exec --only firestore,storage --project demo-sparecode "npm --prefix functions run test:rules"
firebase emulators:exec --only firestore,storage --project demo-sparecode "npm --prefix functions run test:functions"
```

Android JVM unit tests:

```sh
./gradlew :app:testDebugUnitTest
```

## What's covered

- **Security rules** (`functions/test/rules`, vitest + `@firebase/rules-unit-testing`): listingSecrets only for seller and buyer; no client writes to listings, orders, listingSecrets, codeHashes, brands, disputes, gifts; users can edit profile keys only, never `payout`; admin claim reads orders, disputes, brand applications; brand application create checks; Storage proofs (owner only, image, under 5 MB), avatars (owner writes, image, under 3 MB), updates (read only).
- **Cloud Functions** (`functions/test/functions`): callables run through `.run()` against the Firestore emulator. Razorpay is an in-memory fake (`fakeRazorpay.ts`, wired in `test/setup.ts`), so nothing hits the network. Covers createListing, removeListing, checkCoupon, startCheckout, confirmPayment/fulfil, confirmOrder/payoutToSeller, disputeOrder, resolveDispute and the admin callables.
- **Android** (`app/src/test`): draft validation, Format.kt, UiState mapping, error message mapping, price formatting, local search.

## Not covered

- Instrumented and Compose UI tests.
- Live Razorpay (test or live mode), webhooks end to end, signature of real webhook payloads.
- `razorpayWebhook`, `registerPayoutUpi`, `deleteAccount`, gifts, brands, AI search, scheduled jobs.
