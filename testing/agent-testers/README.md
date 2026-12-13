# AI agent testing for BizQuote

BizQuote is tested with [mobile-agent-testers](https://github.com/pierridotite/mobile-agent-testers): Claude Code
agents, each on its own Android emulator on GitHub Actions, play personas and report bugs with screenshots.
The framework lives in its own repo, a copy of the upstream template:
<https://github.com/Shashwat2104/bizquote-agent-testers>. Its scripts are not modified.

- [UPSTREAM_FEATURE_COVERAGE.md](UPSTREAM_FEATURE_COVERAGE.md): every upstream feature, its status and evidence.
- [BIZQUOTE_TESTING_MAP.md](BIZQUOTE_TESTING_MAP.md): screens, journeys, validation rules, limits.
- [build-debug-apk.sh](build-debug-apk.sh): the build command the testers repo runs on the BizQuote checkout.

## One-time setup (owner of the testers repo)

Needs the GitHub CLI (`gh auth login` done), Git for Windows or bash, and a Claude subscription or API key.

1. Clone the testers repo and run upstream's setup. It makes the key pair (private half in
   `~/.mobile-agent-testers/`, never commit it), sets `ARTIFACT_PASSPHRASE`, and asks for the Claude token:
   ```bash
   git clone https://github.com/Shashwat2104/bizquote-agent-testers && cd bizquote-agent-testers
   ./setup.sh        # Windows: .\setup.ps1 ; for the token run `claude setup-token` in another terminal
   ```
2. Turn on the Firebase Local Emulator Suite in the testers repo. No Firebase console change and no production data:
   ```bash
   gh variable set FIREBASE_EMULATORS --body true
   ```
   The `android` job then starts Auth, Firestore and the `paymentApi` function (project `demo-bizquote`, dummy Razorpay
   secrets) and creates the user `agent-tester@example.com`. Build with `build-debug-apk.sh --emulators`: the APK
   talks to `10.0.2.2` only and shows "Sign in as test user (debug build)". Each run gets an empty database.
   The job also writes `results/<persona>/crash-logcat.txt` and `firebase-emulators.log`.
3. Optional, for a real Firebase project instead: set `BUILD_ARGS` (`AGENT_TEST_EMAIL=... AGENT_TEST_PASSWORD=...
   PAYMENT_API_BASE_URL=... RAZORPAY_KEY_ID=...`) and build without `--emulators`. This needs Email/Password sign-in
   and a test user in that project.

## Runs

Run these from the testers repo clone. The common inputs:

```bash
B="-f source_repo=Shashwat2104/BizQuote -f ref=feat/issue-3-agent-testers -f app_dir=. \
   -f app_id=com.aistudio.bizquote.qtxrkp -f ios_personas=none \
   -f android_build=\"bash testing/agent-testers/build-debug-apk.sh --emulators\" \
   -f apk_path=app/build/outputs/apk/debug/app-debug.apk"
```

| Goal | Extra inputs | Model? |
|---|---|---|
| Map screens with the robot | `-f android_personas=anna -f map=robot` | No |
| What changed since the kept map | `-f android_personas=anna -f map=changes` | No |
| Explore as new users, keep and replay the paths | `-f android_personas=anna,malik,grace,lucia -f replay_path=true` | Yes |
| One BizQuote journey end to end | `-f android_personas=anna,grace -f brief=briefs/bizquote.md -f replay_path=true -f record_video=true` | Yes |
| Improvement report | `-f android_personas=malik -f brief=briefs/improve.md` | Yes |
| Reproduce a bug | `-f android_personas=anna,grace -f bug_report="steps..."` | Yes |
| Replay kept traces 20 times (regression) | `-f android_personas=anna -f replay_traces=traces/bizquote -f replay_times=20` | No |
| Planted-defect check | the explore or journey run with `-f ref=test/planted-defects` | Yes |

Example (bash, single line to avoid quoting issues):

```bash
gh workflow run agent-testers.yml -f source_repo=Shashwat2104/BizQuote -f ref=feat/issue-3-agent-testers -f app_dir=. -f app_id=com.aistudio.bizquote.qtxrkp -f ios_personas=none -f android_build="bash testing/agent-testers/build-debug-apk.sh" -f apk_path=app/build/outputs/apk/debug/app-debug.apk -f android_personas=anna -f map=robot
```

Then download and decrypt the reports (needs `python3` on PATH for the summary):

```bash
bash scripts/collect.sh <run id>          # runs/<id>/SUMMARY.md, runs/<id>/<persona>/results/...
python3 scripts/dashboard.py runs/<id>    # local map of every screen (agent runs only: needs trace.json)
python3 scripts/compare.py runs/<A> runs/<B>
```

The build log is encrypted too. To read it after a failed build:

```bash
R=<run id>; gh run download $R -n build-log-android -D runs/$R/buildlog
K=$(ls runs/$R/buildlog/*.key.bin); N=$(basename $K .key.bin)
openssl pkeyutl -decrypt -inkey ~/.mobile-agent-testers/Shashwat2104_bizquote-agent-testers.pem -pkeyopt rsa_padding_mode:oaep -in $K \
  | openssl enc -d -aes-256-cbc -pbkdf2 -in runs/$R/buildlog/$N.tgz.enc -pass stdin -out runs/$R/buildlog/l.tgz
tar xzf runs/$R/buildlog/l.tgz -C runs/$R/buildlog && less runs/$R/buildlog/results/build-android.log
```

## Rules

- In emulator mode every run starts from an empty emulator database; nothing reaches production. Online payment
  steps reach only the local `paymentApi` with dummy keys.
- Agents never pay and never use a Google account.
- `test/planted-defects` holds deliberate bugs (marked `PLANTED DEFECT`). Never merge it.
- Debug APKs built with `BUILD_ARGS` contain a real test login. Do not publish them (`keep-apk.yml`) without
  rotating the test password afterwards. `--emulators` APKs hold only the emulator-only login.
