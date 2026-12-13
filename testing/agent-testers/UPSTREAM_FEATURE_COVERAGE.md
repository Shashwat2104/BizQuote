# Upstream feature coverage: mobile-agent-testers for BizQuote

- Upstream: <https://github.com/pierridotite/mobile-agent-testers>, audited at commit `c402b90` (2026-12-11).
- Pinned by upstream: Explore-Compile-Replay (ECR) `f89aa1343119a0b95d95a9342e558b2d6db847ec`, Maestro 2.12.1,
  `reactivecircus/android-emulator-runner@v2`, Java Temurin 17, Playwright 1.58.0. Claude Code is installed from npm, unpinned.
- App under test: BizQuote, native Kotlin + Compose, package `com.aistudio.bizquote.qtxrkp`.
- Testers repo (template copy, upstream scripts unchanged): <https://github.com/Shashwat2104/bizquote-agent-testers>.
- Last updated: 2026-12-13.

Status values: `NOT_STARTED`, `IN_PROGRESS`, `IMPLEMENTED`, `TESTED`, `FIXED`, `PASS`, `BLOCKED`, `NOT_APPLICABLE`.
A row is `PASS` only with execution evidence. Configuration alone is never `PASS`.

## How the integration is built

```
BizQuote repo (this repo)                       Testers repo (upstream template, scripts unchanged)
  app/: debug-only test login         <-- checkout --  .github/workflows/agent-testers.yml
  testing/agent-testers/build-debug-apk.sh  <-------   android_build input
  testing/agent-testers/*.md (docs)                    briefs/bizquote.md, traces/bizquote/map.json
                                                       results_public.pem (private key on the engineer's PC)
```

Upstream assumes its own repo root (`scripts/...`, `results/...`) and runs on GitHub Actions. Copying it into
BizQuote would mean changing upstream paths. So the testers repo is a plain copy of the template, and the
workflow checks BizQuote out with `source_repo=Shashwat2104/BizQuote`.

## Runs used as evidence

All runs are in the testers repo, `https://github.com/Shashwat2104/bizquote-agent-testers/actions/runs/<id>`.

| Run id | What | Result |
|---|---|---|
| 49092930815, 49092971011, 49093235647 | Upstream unit tests (`tests.yml`) on Ubuntu, Python 3.9 + 3.13, compileall, shellcheck | success |
| 49093253081 | Replay check (ECR + Maestro on the demo app, no model) | success |
| 49093257088 | Map check (robot on the demo app, no model) | success |
| 49093260880 | BizQuote, `map=robot`, `replay_path=true` | build failed: blank `BuildConfig` field (fix 3) |
| 49093796068 | Same, after a first fix attempt | build failed: same cause, first fix was wrong (fix 3) |
| 49094087672 | Same, after fix 3 | success: build, install, launch, robot map, encrypted results |
| 49094830696 | BizQuote, `map=changes`, `record_video=true` | success: `changes: 0 new screens, 0 changed, 1 unchanged, 0 not reached` |
| 49097294041 | `--emulators`, `malik`, `map=robot`, `replay_path=true` | success; emulators up, test user created; sign-in refused (fix 7); `replay: pass, 3 steps` |
| 49098169430 | Same after fix 7 | success; signed in; 3 screens; 4 traces, 2 replay `pass`; app exits logged (fix 8) |
| 49099335088, 49100064362 | Same, crash log attempts | success; app left at sign-in once in each; crash log empty (fix 9) |
| 49103707610 | Same after fixes 8-9 | success; 8 app starts all `Using the Firebase Local Emulator Suite at 10.0.2.2`, 13 screens, no BizQuote crash (one `com.android.systemui` crash of the emulator image) |
| 49105691953, 49105712530 | `replay_traces` D1, first try | trace refused by `ecr validate` (`persona.profile`) |
| 49106331910, 49106353379 | `replay_traces` D1, planted vs feature build | `3 bug` vs `3 fixed` |

Run 49094087672 in detail:
- Built `Shashwat2104/BizQuote` `feat/issue-3-agent-testers` at `ec8398d`, APK SHA-256 `201e3e9d939a874c4f6295ad9debaf2c372975cca55...` (run summary).
- Emulator: persona `anna`, Nexus 5 profile, API 30. `adb install`: `Performing Streamed Install` / `Success`.
- Package check: all 21 nodes of the captured screen tree have `package="com.aistudio.bizquote.qtxrkp"`.
- Screenshot `map-01/01.png` (540×960, half of 1080×1920) shows the sign-in screen.
- Results decrypted locally with `bash scripts/collect.sh 49094087672` (private key `~/.mobile-agent-testers/`).

## Matrix

| # | Feature | Source | How it runs for BizQuote | Applies? | Status | Evidence / reason |
|---|---|---|---|---|---|---|
| 1 | One-time setup | `setup.sh`, `setup.ps1` | Key pair, `ARTIFACT_PASSPHRASE`, public key commit, Claude token | Yes | BLOCKED (partly done) | Key pair, `ARTIFACT_PASSPHRASE` and public key done with upstream's own commands (key SHA-256 `c38020ed...`, not the template key). The Claude token needs the owner's browser login (`claude setup-token`) |
| 2 | Plan job / persona matrix / template-key guard | `scripts/matrix.py` | Every run | Yes | PASS | `plan` job success in every BizQuote run (table "Runs") |
| 3 | Android build, custom command | `scripts/build/android.sh` + `build-debug-apk.sh` | `android_build="bash testing/agent-testers/build-debug-apk.sh"`, `apk_path=app/build/outputs/apk/debug/app-debug.apk` | Yes | PASS (after fixes 1-3) | Runs 49094087672 (real-Firebase config) and 49098169430+ (`--emulators`): `build-android` success, APK SHA-256 in each run summary |
| 4 | Framework auto-detection | `scripts/build/detect.sh` | Not reached | No | NOT_APPLICABLE | With a custom build command upstream skips detection. The automatic native build cannot build BizQuote (fixes 1-2), so the custom command is required |
| 5 | Build arguments | `scripts/build/args.sh` | Not reached | Replaced | NOT_APPLICABLE | Upstream ignores `build_args` with a custom build. `build-debug-apk.sh` reads the `BUILD_ARGS` secret itself, values only on stdin and in env, like upstream |
| 6 | Encrypted APK artifact | workflow | Every run | Yes | PASS | `app-android` uploaded, decrypted in the `android` job, installed (`Success`) |
| 7 | Emulator per persona | workflow `android` job | Every run | Yes | PASS | Nexus 5, API 30, booted; screenshot at its resolution |
| 8 | Persona device settings (locale, font scale, theme, contrast, network, geo) | `run_agent.sh` | Every run | Yes | IN_PROGRESS | The script ran without error, but it applies settings silently. Font scale 1.3 and en-GB are not proven yet by an independent read (`adb shell settings get system font_scale`); planned in the first agent run |
| 9 | Colour-blindness filter on screenshots | `scripts/color_filter.py` | Persona `felipe` | Yes | NOT_STARTED | Needs an agent run with `felipe` |
| 10 | Analytics host blocking | workflow + `run_agent.sh` | Every run | Yes | PASS | dnsmasq step ran; `run_agent.sh` aborts when a blocked host resolves, and both runs continued |
| 11 | Headless Claude agent | `run_agent.sh` | Every non-map run | Yes | BLOCKED | No `CLAUDE_CODE_OAUTH_TOKEN` / `ANTHROPIC_API_KEY` secret |
| 12 | Screen capture (PNG + element list) | `scripts/android/screen.py` | Agent and robot | Yes | TESTED | Robot wrote `01.png` + `01.xml`. The agent path needs the model |
| 13 | Typing tool | `scripts/android/type.py` | Agent | Yes | BLOCKED | Needs the agent (row 11) |
| 14 | Accessibility check line | `scripts/a11y.py` | In each agent screen capture | Yes | BLOCKED | Needs the agent |
| 15 | Agent status classification | `scripts/agent_status.py` | After each agent | Yes | BLOCKED | Needs the agent |
| 16 | Explore brief | `AGENT_BRIEF.md` | default `brief` | Yes | BLOCKED | Needs the agent |
| 17 | BizQuote feature brief | `briefs/bizquote.md` (testers repo) | `-f brief=briefs/bizquote.md` | Yes | BLOCKED (implemented) | Committed in the testers repo; needs the agent and the test account |
| 18 | Improvement brief | `briefs/improve.md` | `-f brief=briefs/improve.md` | Yes | BLOCKED | Needs the agent |
| 19 | Reproduce a bug report | `scripts/bug_report.sh`, `briefs/reproduce.md` | `-f bug_report="..."` | Yes | BLOCKED | Needs the agent |
| 20 | Map brief (agent) | `briefs/map.md` | `-f brief=briefs/map.md` | Yes | BLOCKED | Needs the agent |
| 21 | Map robot (no model) | `scripts/android/crawl.py` | `-f map=robot` | Yes | PASS | Run 49103707610 (emulator mode, `malik`): signed in with the test button, 13 screens (dashboard, Settings, Plans & Billing, New Quotation, Add Product / Service, Customers, Add New Customer, Select Customer, dialogs). On `anna` (run 49094087672) 0 taps: no control above the fold and the robot never scrolls (finding F1) |
| 22 | Map robot + agent / + haiku | `run_agent.sh`, `scripts/map_stats.py` | `-f map=robot+agent` | Yes | BLOCKED | Needs the agent |
| 23 | Map changes (no model) | `scripts/map_diff.py` | `-f map=changes`, kept map `traces/bizquote/map.json` | Yes | PASS | Run 49094830696: `changes: 0 new screens, 0 changed, 1 unchanged, 0 not reached`; `changes.md` in the results |
| 24 | Video recording | `run_agent.sh` | `-f record_video=true` | Yes | BLOCKED | Run 49094830696 recorded nothing. Not a fault: in `run_agent.sh` the `map=changes` branch (line 70) exits before the video step (line 97). Video needs an agent run |
| 25 | Action log shim + trace | `scripts/android/shim/adb`, `scripts/ecr_trace.py` | Every Android run | Yes | PASS | Run 49098169430: `trace: 37 steps, 2 typed texts kept apart`, `12 taps: 8 by name, 1 by id, 3 by position`; `trace.json` + `trace.params.json` per map folder |
| 26 | Replay after the agent | `scripts/ecr_replay.py` | `-f replay_path=true` | Yes | PASS | Run 49097294041: `replay: pass, 3 steps with no model in 25 s`. Run 49098169430: 2 traces `pass`, 2 stopped at step 3-4 when the app was not running (see "Open issues") |
| 27 | Replay kept traces N times | `scripts/replay_set.py` | `-f replay_traces=traces/bizquote` | Yes | PASS | Trace `traces/bizquote/malik/products-tab-opens-products.trace.json`, `replay_times=3`: run 49106331910 (planted build) `3 of 3 ... (3 bug), 1 with the network of the tools closed (bug)`; run 49106353379 (feature build) `3 fixed`, no crash. Public artifact `replays-malik` |
| 28 | Agent repair of a broken step | `scripts/repair.py` | `-f repair=3` | Yes | BLOCKED | Needs traces and the model |
| 29 | Goal check | `scripts/goal_check.py` | After an exploration | Yes | NOT_STARTED | Runs automatically after an agent exploration when `traces/bizquote/<persona>/` holds traces with checks; needs the agent (row 11) |
| 30 | Checks: known bug / fixed verdicts | ECR + dashboard | Add a check, replay | Yes | PASS | Same runs as row 27: the check `product-search-shown` recorded `observed: failed` gives `bug` on the planted build and `fixed` on the feature build. First version of the trace refused by `ecr validate` (`persona.profile` missing), fixed |
| 31 | Results encryption | `scripts/encrypt_results.sh` | Every job | Yes | PASS | `results-anna` artifacts of 2 runs decrypted with the local private key |
| 32 | Collect + decrypt | `scripts/collect.sh` | `bash scripts/collect.sh <run id>` | Yes | PASS | Ran on Windows Git Bash for both runs (needs `python3` on PATH for the summary) |
| 33 | Summary report | `scripts/summarize.py` | Called by `collect.sh` | Yes | PASS | `runs/49094830696/SUMMARY.md` written (0 reports: robot only) |
| 34 | Issue drafts | `scripts/draft_issues.py` | Dry run on a summary | Yes | BLOCKED | Needs agent findings. Never with `--create` without the owner's approval |
| 35 | Webhook notification | `scripts/notify.py` | `SUMMARY_WEBHOOK_URL` | Optional | BLOCKED | No webhook exists for this project |
| 36 | Version comparison | `scripts/compare.py` | `compare.py runs/A runs/B` | Yes | BLOCKED | Needs two agent runs (planted-defect branch vs feature branch) |
| 37 | Dashboard | `scripts/dashboard.py` | `python3 scripts/dashboard.py runs/<id>` | Yes | PASS | `python3 scripts/dashboard.py runs/49103707610 --no-browser`: `7 paths`, `/api/run` answers with 7 personas/paths (token required, 127.0.0.1 only). Demo export also works |
| 38 | Screen merges by Claude | `scripts/merge_screens.py` | local `claude` | Optional | BLOCKED | Needs traces |
| 39 | Keep APK | `keep-apk.yml` | Within 3 days of a build | Yes | NOT_STARTED | Publishes the APK. Run only on an APK built without the test login, or rotate the test password after |
| 40 | Replay self-check | `replay-check.yml` | `gh workflow run replay-check.yml` | Yes | PASS | Run 49093253081 success |
| 41 | Map self-check | `map-check.yml` | `gh workflow run map-check.yml` | Yes | PASS | Run 49093257088 success |
| 42 | Upstream unit tests | `tests.yml`, `tests/` | On push in the testers repo | Yes | PASS | Ubuntu runs above. On Windows 247 pass, 48 fail, 7 errors, 3 skipped, from Windows-only causes (Windows paths given to bash, stub binaries without shebang support, file locks); upstream supports Linux and macOS only |
| 43 | Model choice / cheaper models | `scripts/llm_env.sh` | `-f model=haiku` | Yes | BLOCKED | Needs a model secret |
| 44 | Demo pack / public demo site | `demo_pack.py`, `dashboard_demo.py`, `demo-site.yml` | | No | NOT_APPLICABLE | Would publish BizQuote screens publicly; not needed to test the app. (`demo-site.yml` ran once on the template's own demo data at repo creation) |
| 45 | iOS build + Simulator testers | `scripts/build/ios.sh`, `scripts/ios/*` | | No | NOT_APPLICABLE | BizQuote has no iOS app. Every run sets `ios_personas=none` |
| 46 | Web testers | `scripts/web/*` | | No | NOT_APPLICABLE | `public/` is a store-assets page, not a product web app |
| 47 | GitLab CI | `.gitlab-ci.yml` | | No | NOT_APPLICABLE | BizQuote is on GitHub |
| 48 | Claude Code plugin + setup skill | `plugins/`, `skills/` | | Optional | NOT_APPLICABLE | Same steps done by hand and documented; the skill adds no runtime feature |
| 49 | Release workflow | `release.yml` | | No | NOT_APPLICABLE | Releases the framework itself |

Totals (49 rows): 18 PASS, 1 TESTED, 1 IN_PROGRESS, 18 BLOCKED, 3 NOT_STARTED, 8 NOT_APPLICABLE. Every
BLOCKED row waits on the model secret (`CLAUDE_CODE_OAUTH_TOKEN`). The Firebase test account is no longer needed:
runs use the Firebase Local Emulator Suite (fix 6).

## Integration fixes

| # | Problem | Root cause | Fix | Verified |
|---|---|---|---|---|
| 1 | Debug APK cannot be signed in CI | `app/build.gradle.kts` signs debug with `${rootDir}/debug.keystore`, which is gitignored | `build-debug-apk.sh` makes a throwaway keystore when missing. The signing config is unchanged (the file says not to change it) | Run 49094087672 |
| 2 | Compile fails on `R.string.default_web_client_id` | Only the google-services plugin defines it; `app/google-services.json` is not tracked, and `missingGoogleServicesStrategy = WARN` only warns | The script copies the tracked `public/assets/aistudio/google-services__1__0e81bc1a.json` (package `com.aistudio.bizquote.qtxrkp`) | Run 49094087672 |
| 3 | `BuildConfig.java`: `String AGENT_TEST_EMAIL = ;` | The Secrets Gradle plugin strips surrounding quotes, then leaves an empty value unquoted. A first fix (`""` defaults, commit `495a98e`) failed for that reason (run 49093796068) | The test-login fields left the plugin: `app/build.gradle.kts` sets `""` in `defaultConfig` and, for debug only, reads Gradle properties `agentTestEmail` / `agentTestPassword`, passed as `ORG_GRADLE_PROJECT_*` env vars. `.env.example` is back to its `main` content | Run 49094087672 |
| 4 | Agents cannot pass sign-in | Sign-in is Google-only; the CI emulator image has no Google account | Debug-only button "Sign in as test user (debug build)" when `BuildConfig.DEBUG` and the email is set | Build passes; the button needs the `BUILD_ARGS` secret to appear |
| 6 | No way past sign-in without changing the Firebase console | The owner may not change the console; production also must not get test data | Firebase Local Emulator Suite on the runner. App, debug only: `FIREBASE_EMULATOR_HOST` (Gradle property), project `demo-bizquote`, Auth/Firestore `useEmulator`, cleartext to `10.0.2.2` only. Build: `build-debug-apk.sh --emulators`. Testers repo: 4 steps in the `android` job behind the repo variable `FIREBASE_EMULATORS=true` (the 25-input limit is reached) | Runs 49103707610, 49106331910, 49106353379 |
| 7 | Test sign-in refused although emulator mode was built | `FirebaseInitProvider` starts the default app for the real project before `MainActivity`, so the `getApps().isEmpty()` guard skipped the emulator setup and sign-in went to production (refused there: Email/Password is off; nothing written) | First: replace the default app (commit `6e12214`); it raced with background components (fix 8). Final: emulator builds disable `FirebaseInitProvider` with a manifest placeholder (commit `d697ff1`) | Run 49103707610: `Using the Firebase Local Emulator Suite` on every start |
| 8 | No crash stack trace in the results | `crawl.py` reads and clears the crash buffer and keeps only "an error was logged" | Testers repo: a logcat reader (crash buffer, `AndroidRuntime:E`, `BizQuoteStartup`) writes `results/<persona>/crash-logcat.txt`, emulator mode only | Run 49103707610: 35 lines kept |
| 9 | That reader stayed empty | The emulator runner starts each script line in its own shell, and `run_agent.sh` restarts adbd (`adb root`) to set the locale, which ends a logcat stream | Reader on the agent's line, reconnecting in a loop | Run 49103707610 |
| 5 | `collect.sh` summary step fails on Windows | It calls `python3`, which Windows does not have | Put a `python3` on PATH (Python 3.9+, Pillow not needed for the summary) | Run 49094830696 summary written |

## Open issues

- Runs 49098169430, 49099335088 and 49100064362 logged the app leaving the screen right after "Sign in as test user"
  (the robot saw the launcher; the two longer replays of 49098169430 stopped with "the app not running"). The first
  two ran with the replaced-app code of fix 7, the third with the final code, before the crash log worked. Since
  fix 9: 8 starts + 6 replays signed in with no BizQuote crash. Not root-caused: the crash log will show it if it comes back.

## Changes to the upstream workflow (testers repo only)

All in `.github/workflows/agent-testers.yml`, all off unless the repo variable `FIREBASE_EMULATORS` is `true`:
"App source for the Firebase emulators", `setup-node` 22, "Firebase Local Emulator Suite" (firebase-tools 15.39.0,
Java 21, dummy Razorpay secrets, test user), "Firebase emulator log into the results", and the crash log reader on the
`script:` line of "Emulator + agent". Upstream's scripts are not changed.

## Findings in BizQuote so far

| # | Finding | Evidence | Severity |
|---|---|---|---|
| F1 | On a small phone with 130% text (persona `anna`: Nexus 5, Android 11, en-GB, font 1.3), the only sign-in button "Continue with Google" is below the fold. The first screen has no visible control; the user must scroll to find how to start | Run 49094087672, `map-01/01.png`; robot found 0 tappable controls on screen | minor (UX), confirmed on the screenshot |
