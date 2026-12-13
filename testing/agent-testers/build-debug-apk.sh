#!/usr/bin/env bash
# Debug APK for mobile-agent-testers. Upstream calls it from the BizQuote checkout through its
# android_build input; set apk_path=app/build/outputs/apk/debug/app-debug.apk.
# Upstream's automatic native build (./gradlew assembleDebug) cannot run here alone, because:
#  1. debug signing needs debug.keystore, which is gitignored: a throwaway one is made.
#  2. R.string.default_web_client_id comes only from google-services.json: the tracked config is copied.
#  3. The test login and backend URL come from the BUILD_ARGS secret (KEY=VALUE pairs), written to .env.
set -euo pipefail

if [ ! -f debug.keystore ]; then
  keytool -genkeypair -v -keystore debug.keystore -storepass android -keypass android \
    -alias androiddebugkey -keyalg RSA -keysize 2048 -validity 10000 \
    -dname "CN=Android Debug,O=Android,C=US" >/dev/null 2>&1
  echo "debug.keystore created"
fi

if [ ! -f app/google-services.json ]; then
  cp public/assets/aistudio/google-services__1__0e81bc1a.json app/google-services.json
  echo "app/google-services.json copied from public/assets/aistudio"
fi

# Values never reach argv or the log: parsed from stdin, only key names are printed.
if [ -n "${BUILD_ARGS_SECRET:-}" ]; then
  printf '%s' "$BUILD_ARGS_SECRET" | python3 -c '
import shlex, sys
allowed = {"AGENT_TEST_EMAIL", "AGENT_TEST_PASSWORD", "PAYMENT_API_BASE_URL", "RAZORPAY_KEY_ID"}
pairs = {}
for item in shlex.split(sys.stdin.read()):
    key, sep, value = item.partition("=")
    if not sep or key not in allowed:
        sys.exit("BUILD_ARGS secret: unexpected entry (expected KEY=VALUE with KEY in %s)" % sorted(allowed))
    # The Secrets plugin pastes values into BuildConfig.java: quote them here, refuse what would break the literal
    if any(c in value for c in "\n\r\"\\"):
        sys.exit("BUILD_ARGS secret: newline, quote or backslash in the value of " + key)
    pairs[key] = value
with open(".env", "w") as f:
    for key, value in pairs.items():
        f.write('%s="%s"\n' % (key, value))
print(".env written with: " + ", ".join(sorted(pairs)))
'
else
  echo "No BUILD_ARGS secret: .env.example defaults apply (no test login, placeholder backend URL)"
fi

chmod +x gradlew
./gradlew assembleDebug --build-cache --no-daemon
