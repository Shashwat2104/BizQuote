#!/usr/bin/env bash
# Debug APK for mobile-agent-testers. Upstream calls it from the BizQuote checkout through its
# android_build input; set apk_path=app/build/outputs/apk/debug/app-debug.apk.
# Upstream's automatic native build (./gradlew assembleDebug) cannot run here alone, because:
#  1. debug signing needs debug.keystore, which is gitignored: a throwaway one is made.
#  2. R.string.default_web_client_id comes only from google-services.json: the tracked config is copied.
#  3. The test login and backend URL come from the BUILD_ARGS secret (KEY=VALUE pairs).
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

chmod +x gradlew

# --emulators: the app talks to the Firebase Local Emulator Suite that the testers repo starts on the
# runner (10.0.2.2 from the Android emulator). No production data, no secret: this user exists only in
# that Auth emulator. Keep these values in step with the "Firebase Local Emulator Suite" workflow step.
if [ "${1:-}" = --emulators ]; then
  export ORG_GRADLE_PROJECT_firebaseEmulatorHost=10.0.2.2
  export ORG_GRADLE_PROJECT_agentTestEmail=agent-tester@example.com
  export ORG_GRADLE_PROJECT_agentTestPassword=emulator-only-password
  printf '%s\n' "PAYMENT_API_BASE_URL=http://10.0.2.2:5001/demo-bizquote/asia-south1/paymentApi" \
    "RAZORPAY_KEY_ID=rzp_test_emulator" > .env
  echo "Build for the Firebase Local Emulator Suite (10.0.2.2, project demo-bizquote)"
  exec ./gradlew assembleDebug --build-cache --no-daemon
fi

# Values never reach argv or the log: read from stdin, only key names are printed.
# Backend keys go to .env (Secrets Gradle plugin). The test login goes to Gradle properties through
# ORG_GRADLE_PROJECT_* env vars, read only by the debug build type in app/build.gradle.kts.
printf '%s' "${BUILD_ARGS_SECRET:-}" | python3 -c '
import os, shlex, sys
to_env_file = {"PAYMENT_API_BASE_URL", "RAZORPAY_KEY_ID"}
to_gradle = {"AGENT_TEST_EMAIL": "agentTestEmail", "AGENT_TEST_PASSWORD": "agentTestPassword"}
env, dotenv = dict(os.environ), {}
for item in shlex.split(sys.stdin.read()):
    key, sep, value = item.partition("=")
    if not sep or key not in to_env_file | set(to_gradle):
        sys.exit("BUILD_ARGS secret: unexpected entry (expected KEY=VALUE with KEY in %s)" % sorted(to_env_file | set(to_gradle)))
    # Both paths paste the value into BuildConfig.java: refuse what would break the string literal
    if not value or any(c in value for c in "\n\r\"\\"):
        sys.exit("BUILD_ARGS secret: empty value, or newline, quote or backslash in the value of " + key)
    if key in to_gradle:
        env["ORG_GRADLE_PROJECT_" + to_gradle[key]] = value
    else:
        dotenv[key] = value
if dotenv:
    with open(".env", "w") as f:
        f.writelines("%s=%s\n" % kv for kv in dotenv.items())
given = sorted(dotenv) + sorted(k for k in to_gradle if "ORG_GRADLE_PROJECT_" + to_gradle[k] in env)
print("From the BUILD_ARGS secret: " + (", ".join(given) or "nothing (no test login, placeholder backend URL)"))
sys.stdout.flush()
os.execvpe("./gradlew", ["./gradlew", "assembleDebug", "--build-cache", "--no-daemon"], env)
'
