# Upstream feature coverage: mobile-agent-testers for BizQuote

- Upstream: <https://github.com/pierridotite/mobile-agent-testers>, audited at commit `c402b90` (2026-12-11).
- Pinned by upstream: Explore-Compile-Replay (ECR) `f89aa1343119a0b95d95a9342e558b2d6db847ec`, Maestro 2.12.1,
  `reactivecircus/android-emulator-runner@v2`, Java Temurin 17, Playwright 1.58.0. Claude Code is installed from npm, unpinned.
- App under test: BizQuote, native Kotlin + Compose, package `com.aistudio.bizquote.qtxrkp` (`app/build.gradle.kts:16`).
- Testers repo (upstream template copy): `shashwat2104/bizquote-agent-testers` (public).

Status values: `NOT_STARTED`, `IN_PROGRESS`, `IMPLEMENTED`, `TESTED`, `FIXED`, `PASS`, `BLOCKED`, `NOT_APPLICABLE`.
A row is `PASS` only with execution evidence in the Evidence column. Configuration alone is never `PASS`.

## How the integration is built

```
BizQuote repo (this repo)                      Testers repo (upstream template, unmodified scripts)
  app/ ... debug-only test login  <-- checkout --  .github/workflows/agent-testers.yml
  testing/agent-testers/build-debug-apk.sh <------   android_build input
  testing/agent-testers/*.md (docs)                briefs/bizquote.md, traces/bizquote/<persona>/
                                                   results_public.pem (key on the engineer's PC)
```

Upstream assumes its own repo root (`scripts/...`, `results/...`) and runs on GitHub Actions. Copying it into
BizQuote would mean changing upstream paths. So the testers repo is a plain copy of the template, and
BizQuote is checked out with `source_repo=shashwat2104/BizQuote`.

## Matrix

| # | Feature | Purpose | Source | Config / deps | How to run | Expected output | Applies? | Status | Evidence / reason |
|---|---|---|---|---|---|---|---|---|---|
| 1 | One-time setup | Key pair, `ARTIFACT_PASSPHRASE`, Claude token secret, commit public key | `setup.sh`, `setup.ps1` | `gh` logged in, `openssl`, Claude token | `.\setup.ps1` in the testers clone | Secrets set, `results_public.pem` committed | Yes | BLOCKED | Needs `gh auth login` and a Claude token typed by the owner |
| 2 | Plan job / persona matrix | Turn persona ids into a job matrix, refuse the template key | `scripts/matrix.py`, `plan` job | `personas.json` | Every workflow run | Matrix JSON in the job output | Yes | NOT_STARTED | Runs in the first workflow run |
| 3 | Android build, custom command | Build the debug APK | `scripts/build/android.sh` + `testing/agent-testers/build-debug-apk.sh` | `android_build`, `apk_path`, `BUILD_ARGS` secret | `-f android_build="bash testing/agent-testers/build-debug-apk.sh" -f apk_path=app/build/outputs/apk/debug/app-debug.apk` | `app.apk`, its SHA-256 in the run summary | Yes | IMPLEMENTED | The automatic native build fails on BizQuote: no `debug.keystore`, no `google-services.json` (see Fixes) |
| 4 | Framework auto-detection | Pick the build per framework | `scripts/build/detect.sh` | none | `framework=auto` | `native` for BizQuote | Partly | NOT_STARTED | Not used once a custom build is set; checked in the first run log |
| 5 | Build arguments | Extra Gradle args from input and `BUILD_ARGS` secret | `scripts/build/args.sh` | `BUILD_ARGS` secret | Automatic build only | Arg count in the log | Replaced | NOT_APPLICABLE | Upstream ignores `build_args` with a custom build. The `BUILD_ARGS` secret is read by `build-debug-apk.sh` instead, same stdin-only handling |
| 6 | Encrypted APK artifact | Pass the APK between jobs, encrypted | `agent-testers.yml` | `ARTIFACT_PASSPHRASE` | Every run | `app-android` artifact (3 days) | Yes | NOT_STARTED | |
| 7 | Android emulator per persona | One emulator per persona, device profile, API level | `agent-testers.yml` `android` job | KVM on the runner | Every run | Emulator boots | Yes | NOT_STARTED | |
| 8 | Persona device settings | Locale, font scale, dark theme, high contrast, network, geo | `scripts/android/run_agent.sh` | `personas.json` | Every run | Settings applied before launch | Yes | NOT_STARTED | |
| 9 | Colour-blindness filter | Filter applied to screenshots | `scripts/color_filter.py` | Pillow | Persona `felipe` | Filtered PNGs | Yes | NOT_STARTED | |
| 10 | Analytics host blocking | dnsmasq + iptables, run aborts if a host resolves | workflow + `run_agent.sh` | `block_hosts` | Every run | "blocked" check passes | Yes | NOT_STARTED | |
| 11 | Headless Claude agent | Persona agent drives the phone | `run_agent.sh` | `CLAUDE_CODE_OAUTH_TOKEN` or `ANTHROPIC_API_KEY` | Every run | `report.md`, `findings.json` | Yes | BLOCKED | Needs the model secret |
| 12 | Screen capture tool | Screenshot + element list + a11y check + crash log | `scripts/android/screen.py` | adb, Pillow | Used by the agent | `NN.png`, `NN.xml` | Yes | NOT_STARTED | |
| 13 | Typing tool | Replace field text | `scripts/android/type.py` | adb | Used by the agent | Typed text | Yes | NOT_STARTED | |
| 14 | Accessibility check | Unnamed controls, touch targets under 48 dp | `scripts/a11y.py` | none | In every screen capture | `accessibility check` line | Yes | NOT_STARTED | |
| 15 | Agent status classification | finished / max_turns / auth / credit ... | `scripts/agent_status.py` | none | After each agent and in `collect.sh` | Annotation on the run | Yes | NOT_STARTED | |
| 16 | Explore brief (default) | New-user exploration | `AGENT_BRIEF.md` | none | `brief=AGENT_BRIEF.md` | Report per persona | Yes | NOT_STARTED | |
| 17 | Feature brief | One BizQuote journey end to end | `briefs/bizquote.md` (testers repo) | none | `-f brief=briefs/bizquote.md` | Report per persona | Yes | IMPLEMENTED | Written; not run yet |
| 18 | Improvement brief | Hesitations, scores, what to change first | `briefs/improve.md` | none | `-f brief=briefs/improve.md` | `improvements[]` in findings | Yes | NOT_STARTED | |
| 19 | Reproduce a bug report | Yes / no / unclear per phone | `scripts/bug_report.sh`, `briefs/reproduce.md` | `gh` token (issues: read) | `-f bug_report="steps..."` | `reproduced` in findings | Yes | NOT_STARTED | |
| 20 | Map brief (agent) | Find every screen | `briefs/map.md` | none | `-f brief=briefs/map.md` | `screens_found` | Yes | NOT_STARTED | |
| 21 | Map robot | Crawl with no model | `scripts/android/crawl.py` | emulator | `-f map=robot` | `map-NN/`, `findings.json` | Yes | NOT_STARTED | The robot stops at sign-in unless it taps the test button |
| 22 | Map robot + agent / + haiku | Agent only for blocked forms | `run_agent.sh`, `scripts/map_stats.py` | model secret | `-f map=robot+agent` | `map-stats.json` | Yes | NOT_STARTED | |
| 23 | Map changes | What changed since the kept map | `scripts/map_diff.py` | `traces/bizquote/map.json` | `-f map=changes` | `changes.json`, `changes.md` | Yes | NOT_STARTED | Needs a kept map first (row 21) |
| 24 | Video recording | Screen recording per phone | `run_agent.sh` | none | `-f record_video=true` | `video/rec_NN.mp4` | Yes | NOT_STARTED | |
| 25 | Action log shim + trace | Note each tap with the element under the finger | `scripts/android/shim/adb`, `scripts/ecr_trace.py` | none | Every Android run | `actions.tsv`, `trace.json`, `trace.params.json` | Yes | NOT_STARTED | |
| 26 | Replay after the agent | Replay the agent's path with no model | `scripts/ecr_replay.py`, ECR, Maestro | none | `-f replay_path=true` | `replay.json`, `replay:` line | Yes | NOT_STARTED | |
| 27 | Replay kept traces N times | Regression set, last replay offline | `scripts/replay_set.py` | `traces/bizquote/<persona>/`, `REPLAY_PARAMS` secret | `-f replay_traces=traces/bizquote -f replay_times=N` | `replays-<persona>` artifact | Yes | NOT_STARTED | |
| 28 | Agent repair of a broken step | Propose and verify one changed step | `scripts/repair.py`, `briefs/repair.md` | model secret | `-f repair=3` | `repairs-private.json` | Yes | NOT_STARTED | |
| 29 | Goal check | Did the agent reach a kept trace's goal screen | `scripts/goal_check.py` | kept traces | Automatic after an exploration | `goal:` line | Yes | NOT_STARTED | |
| 30 | Checks: known bug / fixed verdicts | A check on a trace step turns replay into `bug` / `fixed` | ECR + dashboard | dashboard | Add a check, then replay | `bug` before the fix, `fixed` after | Yes | NOT_STARTED | |
| 31 | Results encryption | RSA-wrapped AES of `results/` | `scripts/encrypt_results.sh` | `results_public.pem` | Every job | `results-<persona>` artifact | Yes | NOT_STARTED | |
| 32 | Collect + decrypt | Download, decrypt, summarize | `scripts/collect.sh` | `gh`, `openssl`, private key | `bash scripts/collect.sh <run id>` | `runs/<id>/SUMMARY.md` | Yes | BLOCKED | Needs `gh` login |
| 33 | Summary report | Severity table, merged titles | `scripts/summarize.py` | none | Called by `collect.sh` | `SUMMARY.md` | Yes | TESTED | Ran offline on upstream demo data (Windows, Python 3.13): `SUMMARY.md` written |
| 34 | Issue drafts | Draft GitHub issues from the summary | `scripts/draft_issues.py` | `gh` for `--create` | `python3 scripts/draft_issues.py runs/<id>` | Drafts (dry run) | Yes | NOT_STARTED | Dry run only: no issues opened without the owner's say |
| 35 | Webhook notification | Top bugs to Slack / Discord | `scripts/notify.py` | `SUMMARY_WEBHOOK_URL` | Called by `collect.sh` | Message posted | Optional | BLOCKED | No webhook exists for this project |
| 36 | Version comparison | A vs B table | `scripts/compare.py` | two runs | `python3 scripts/compare.py runs/A runs/B` | Markdown report | Yes | NOT_STARTED | Use for the known-defect branch vs the fixed branch |
| 37 | Dashboard (map, lanes, heat map, comments, checks, device menu) | Local web map of every screen | `scripts/dashboard.py`, `dashboard/` | Python 3.9+ | `python3 scripts/dashboard.py runs/<id>` | Local page on 127.0.0.1 | Yes | TESTED | `--demo --export` ran offline on Windows and wrote the static site. Not yet on a BizQuote run |
| 38 | Screen merges by Claude | Merge cards that show the same screen | `scripts/merge_screens.py` | local `claude` | `python3 scripts/merge_screens.py runs/<id>` | `sameAs` entries | Optional | NOT_STARTED | |
| 39 | Keep APK | Pin an APK as a pre-release for identical replays | `.github/workflows/keep-apk.yml` | an existing tag, `contents: write` | `gh workflow run keep-apk.yml ...` | Release asset | Yes | NOT_STARTED | Makes the debug APK public. It contains the test account login: rotate that password afterwards or skip this feature |
| 40 | Replay self-check | ECR + Maestro on the demo app | `.github/workflows/replay-check.yml` | none | `gh workflow run replay-check.yml` | Green job | Yes (framework check) | NOT_STARTED | |
| 41 | Map self-check | Robot on the demo app | `.github/workflows/map-check.yml` | none | `gh workflow run map-check.yml` | Green job | Yes (framework check) | NOT_STARTED | |
| 42 | Upstream unit tests | 305 offline tests, compileall, shellcheck | `.github/workflows/tests.yml`, `tests/` | Python 3.9 / 3.13 on Ubuntu | On push in the testers repo | Green job | Yes (framework check) | IN_PROGRESS | Windows: 247 pass, 48 fail, 7 errors, 3 skipped, all platform causes (Windows paths given to bash, stub binaries without shebang support, file locks). Ubuntu run pending in the testers repo |
| 43 | Model choice / cheaper models | `model`, `llm_base_url` | `scripts/llm_env.sh` | `LLM_API_KEY` for other providers | `-f model=haiku` | Run with that model | Yes | NOT_STARTED | |
| 44 | Demo pack / dashboard demo | Publish a run as a public demo | `scripts/demo_pack.py`, `dashboard_demo.py`, `demo-site.yml` | Pages | | Static site | No | NOT_APPLICABLE | Would publish BizQuote screens with test data publicly. Not needed to test the app |
| 45 | iOS build + Simulator testers | iOS personas | `scripts/build/ios.sh`, `scripts/ios/*` | macOS runner | `ios_personas=...` | | No | NOT_APPLICABLE | BizQuote has no iOS app (Android only). Every run sets `ios_personas=none` |
| 46 | Web testers | Personas in a phone browser | `scripts/web/*` | Playwright | `web_personas=...` | | No | NOT_APPLICABLE | The `public/` folder is a store-assets page, not a product web app |
| 47 | GitLab CI | Same pipeline on GitLab | `.gitlab-ci.yml` | KVM runner | | | No | NOT_APPLICABLE | BizQuote is on GitHub |
| 48 | Claude Code plugin + setup skill | Guided setup from Claude Code | `plugins/`, `skills/` | Claude Code | `/plugin install ...` | | Optional | NOT_APPLICABLE | Same steps done by hand and documented here; the skill adds no runtime feature |
| 49 | Release workflow | Release notes from CHANGELOG | `.github/workflows/release.yml` | | | | No | NOT_APPLICABLE | Releases the framework itself, not the app |

## Fixes and integration decisions

| Problem | Root cause | Fix | Verified |
|---|---|---|---|
| Automatic native build cannot sign the debug APK | `app/build.gradle.kts` signs debug with `${rootDir}/debug.keystore`, which is gitignored | `build-debug-apk.sh` makes a throwaway keystore when it is missing. The signing config is not changed (the file says not to) | Pending first CI build |
| Build fails on `R.string.default_web_client_id` | Only the google-services plugin defines it; `app/google-services.json` is not tracked (`missingGoogleServicesStrategy = WARN` only warns) | The script copies the tracked `public/assets/aistudio/google-services__1__0e81bc1a.json` (package `com.aistudio.bizquote.qtxrkp`, project `gen-lang-client-0178866984`) | Pending first CI build |
| Agents can never pass sign-in | Sign-in is Google-only; the CI emulator image has no Google account | Debug-only button "Sign in as test user (debug build)", shown when `BuildConfig.DEBUG` and `AGENT_TEST_EMAIL` is set. Credentials reach the build only through the `BUILD_ARGS` secret | Pending first CI build and run |
| New quotes fail with placeholder backend URL | `.env.example` holds a placeholder `PAYMENT_API_BASE_URL` | `PAYMENT_API_BASE_URL` goes in the `BUILD_ARGS` secret | Needs the real backend URL from the owner |
| Upstream tests fail on Windows | Upstream supports Linux and macOS only | Run them on Ubuntu (testers repo `tests.yml`) | Pending |
