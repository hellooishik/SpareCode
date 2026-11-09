# Deploying SpareCode

## Firebase app setup

1. Create a Firebase project and add an Android app with package `com.sparecode.app`.
2. Add your SHA-1 fingerprints (Project settings → Your apps): the debug key (`./gradlew signingReport`), your upload key, and the **Play App Signing** key from Play Console. Google sign-in fails without them.
3. Authentication → Sign-in method: enable **Email/Password** and **Google**.
4. Create a Firestore database (region `asia-south1`).
5. Download `google-services.json` into `app/`. Download it again after adding SHA-1s.

## Backend

Firebase Cloud Functions (`functions/`), Firestore and Storage rules. All functions run in `asia-south1`.

Money flow: buyers pay SpareCode (card or UPI). The payment is held 48 hours, then the seller's share is sent to their UPI ID with **RazorpayX Payouts**.

**Prerequisites**
- Firebase project on the **Blaze** plan (Cloud Functions, Firebase Storage for coupon photos, and outbound calls to Razorpay need it). Enable Storage in the console once.
- Firebase CLI: `npm i -g firebase-tools`, then `firebase login`.
- Razorpay account plus **RazorpayX** activated (Dashboard → RazorpayX). Note the RazorpayX **business account number**. Start in **Test mode**.
- Keep the RazorpayX balance funded: payouts are debited from it, not from incoming payments. Payouts queue if the balance is low.

**1. Select the project**
```
firebase use --add            # pick your project, alias "default"
```

**2. Config and secrets**
```
cp functions/.env.example functions/.env    # set RAZORPAY_KEY_ID (rzp_test_… first)
firebase functions:secrets:set RAZORPAY_KEY_SECRET
firebase functions:secrets:set RAZORPAY_WEBHOOK_SECRET   # any strong random string, reused in step 4
firebase functions:secrets:set BRAND_API_KEYS            # JSON map, e.g. {} or {"swiggy":"key"}
firebase functions:secrets:set ANTHROPIC_API_KEY         # Claude API key for SpareCode AI search
```
Also set `RAZORPAYX_ACCOUNT_NUMBER` in `functions/.env`. `PLATFORM_FEE_PERCENT` (default 10) lives there too.

**3. Deploy**
```
firebase deploy --only firestore,storage,functions
```

**4. Razorpay webhook**
Dashboard → Settings → Webhooks → Add:
- URL: `https://asia-south1-<project-id>.cloudfunctions.net/razorpayWebhook`
- Secret: the `RAZORPAY_WEBHOOK_SECRET` value
- Events: `payment.captured`, `order.paid`, `payout.processed`, `payout.failed`, `payout.reversed`, `payout.rejected`

**5. Seed brands and create an admin**
```
gcloud auth application-default login     # or set GOOGLE_APPLICATION_CREDENTIALS
cd functions
npm run seed
npm run make-admin -- you@example.com     # user must have signed in once
```
Admins resolve disputes (`resolveDispute`) and approve brand partners (`approveBrandApplication`).

**Brand code verification**: set `verifier: "http"` and `verifierUrl` on a brand doc and add its key to `BRAND_API_KEYS`. The endpoint receives `POST {code}` with `Authorization: Bearer <key>` and returns `{valid: true|false}`. The `sparecode-demo` brand rejects any code containing `INVALID`, for testing.

**Going live**: switch to `rzp_live_…` keys and the live RazorpayX account number, re-set `RAZORPAY_KEY_SECRET`, add the webhook again in Live mode, fund RazorpayX, and redeploy.

## Play Store

**1. Upload key** (once, keep it safe and backed up)
```
keytool -genkey -v -keystore sparecode-upload.jks -keyalg RSA -keysize 2048 -validity 10000 -alias upload
```
Create `keystore.properties` in the project root (git-ignored):
```
storeFile=sparecode-upload.jks
storePassword=...
keyAlias=upload
keyPassword=...
```

**2. Build**
```
./gradlew bundleRelease     # app/build/outputs/bundle/release/app-release.aab
```
Bump `versionCode` in `app/build.gradle.kts` for every upload.

**3. Before submitting**
- Host a privacy policy and terms, then set `privacy_policy_url`, `terms_url` and `support_email` in `app/src/main/res/values/strings.xml`.
- Play Console → App content: privacy policy URL, **Data safety** (collects name, email, financial info for payouts; data encrypted in transit; users can delete their account in-app), target audience 18+, financial features declaration.
- Account deletion: the in-app option is under Profile → Delete account. Play also asks for a web link where users can request deletion.
- Use live Razorpay keys before the production release, and test the full buy → hold → payout flow with test keys first.
- Brand names and logos are trademarks. Get permission from brands you feature, or swap the favicon-based logos for ones partners provide.
- Release through the **Internal testing** track first.

**SpareCode AI (`aiSearch`)**: uses Claude Opus 5.5 at low effort to understand the search, and its web search (max 3 searches) only when SpareCode has fewer than 3 matches. Limited to 20 searches per user per hour; on any Claude API error it falls back to keyword search.

**Demo codes**: only codes in the `demoCodes` registry pass the coupon checker (brands with a live `http` verifier use their API instead). `npm run seed-demo` (from `functions/`) seeds 200 demo listings and writes the unused test codes to `DEMO_CODES.md`.

## Changing the app without a new version (Remote Config)

Firebase Console → Remote Config → add a parameter with one of these names, set a value, **Publish**. Open apps update within seconds.

| Parameter | Type | What it does |
|---|---|---|
| `homeHeadline` | String | Big headline on the home screen |
| `announcement` | String | Orange banner on home (e.g. "Diwali sale: 0% fee today"). Empty hides it |
| `announcementUrl` | String | Link opened when the banner is tapped |
| `searchHints` | String | Rotating search examples, comma separated |
| `endingSoonHours` | Number | How close to expiry a coupon must be for "Ending soon" (default 72) |
| `reelsEnabled` | Boolean | Show or hide Deal reels |
| `introEnabled` | Boolean | Play the intro video on launch |
| `minVersionCode` | Number | Versions below this must update before use |
| `updateMessage` | String | Text shown when an update is required |

## Updates

- Bump `versionCode` (and `versionName`) in `app/build.gradle.kts` for every release.
- Installs from Google Play update automatically. When a new version is live, the app also downloads it in the background and shows **Restart** to install.
- To force everyone onto a new version, set `minVersionCode` in Remote Config to the new `versionCode` after it's live on Play.
- In-app updates only work for installs from Google Play. Test them with Play Console → Internal testing.
