#!/usr/bin/env bash
# Builds a test version, uploads the APK to Cloud Storage and publishes latest.json on Firebase
# Hosting, so every installed test build downloads and installs it in-app. Testers listed below
# also get it through Firebase App Distribution.
# Usage: scripts/release-test.sh "Release notes" [comma-separated tester emails]
set -euo pipefail
cd "$(dirname "$0")/.."
export PATH="$HOME/.local/node/bin:$PATH"
NOTES="${1:?Usage: scripts/release-test.sh \"release notes\" [testers]}"
TESTERS="${2:-oishik.me112@gmail.com}"
APP_ID="1:291416129956:android:404d828fb1caec64474131"

./gradlew :app:assembleDebug -q
APK=app/build/outputs/apk/debug/app-debug.apk
CODE=$(grep -m1 'versionCode =' app/build.gradle.kts | grep -o '[0-9]\+')
NAME=$(grep -m1 'versionName =' app/build.gradle.kts | sed 's/.*"\(.*\)".*/\1/')

# Send to testers first; App Distribution gives us a link to this build in App Tester.
OUT=$(firebase appdistribution:distribute "$APK" --app "$APP_ID" --project sparecode-app --release-notes "$NOTES" --testers "$TESTERS")
echo "$OUT"
RELEASE_URL=$(echo "$OUT" | grep -o 'https://appdistribution.firebase.google.com/testerapps/[^ ?]*' | head -1)

# Host the APK so every phone can download it, not only App Distribution testers.
APK_URL=$(node scripts/upload-apk.cjs "$APK" "$CODE")
SHA256=$(shasum -a 256 "$APK" | cut -d' ' -f1)

# Tell installed builds about it.
mkdir -p hosting/updates
python3 - "$CODE" "$NAME" "$NOTES" "$RELEASE_URL" "$APK_URL" "$SHA256" > hosting/updates/latest.json <<'PY'
import json, sys
code, name, notes, release_url, apk_url, sha256 = sys.argv[1:]
print(json.dumps({"versionCode": int(code), "versionName": name, "notes": notes, "releaseUrl": release_url,
                  "apkUrl": apk_url, "sha256": sha256}, indent=2))
PY
firebase deploy --only hosting,storage --project sparecode-app --non-interactive
echo "Released $NAME ($CODE)"
