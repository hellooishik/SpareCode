// Uploads a test APK to Cloud Storage (updates/), where every installed test build can download it.
// Usage: node scripts/upload-apk.cjs <apk> <versionCode>   Prints the public download URL.
// Needs scripts/service-account.json (Firebase console > Project settings > Service accounts).
const path = require("path");
const admin = require(path.join(__dirname, "../functions/node_modules/firebase-admin"));

const [apk, code] = process.argv.slice(2);
const bucketName = "sparecode-app.firebasestorage.app";
admin.initializeApp({
  credential: admin.credential.cert(require(path.join(__dirname, "service-account.json"))),
  storageBucket: bucketName,
});

const dest = `updates/sparecode-${code}.apk`;
admin.storage().bucket().upload(apk, {
  destination: dest,
  metadata: { contentType: "application/vnd.android.package-archive", cacheControl: "public, max-age=31536000" },
}).then(() => {
  console.log(`https://firebasestorage.googleapis.com/v0/b/${bucketName}/o/${encodeURIComponent(dest)}?alt=media`);
}).catch((e) => { console.error(e.message); process.exit(1); });
