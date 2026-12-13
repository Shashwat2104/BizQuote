# BizQuote testing map

Read from the code on branch `feat/issue-3-agent-testers`. Paths are under `app/src/main/java/com/example/`
unless they start with another top-level folder.

## Identity and build

| Item | Value | Where |
|---|---|---|
| Package (applicationId) | `com.aistudio.bizquote.qtxrkp` | `app/build.gradle.kts:16` |
| Kotlin namespace | `com.example` | `app/build.gradle.kts:12` |
| Launcher activity | `.MainActivity` | `app/src/main/AndroidManifest.xml` |
| SDK | min 24, target 36, compile 36.1 | `app/build.gradle.kts` |
| Toolchain | AGP 9.1.1, Kotlin 2.4.21, Gradle 9.3.1 | `gradle/libs.versions.toml`, wrapper |
| UI | Jetpack Compose, Material 3, no navigation-compose | |
| Backend | Firebase Auth + Firestore (named database), payment/quota API at `PAYMENT_API_BASE_URL` (`functions/`) | `res/values/firebase_applet_config.xml` |

The package id is also checked at run time: upstream reads it from the built APK with `aapt2 dump packagename`
and prints it in the run log.

### What a CI build needs

1. `debug.keystore` (gitignored). Made by `testing/agent-testers/build-debug-apk.sh`.
2. `app/google-services.json` (not tracked). Without it the Kotlin compile fails on `R.string.default_web_client_id`
   (`ui/screens/SplashAndAuthScreens.kt`). Copied from `public/assets/aistudio/google-services__1__0e81bc1a.json`.
3. `.env` for the Secrets Gradle plugin, for `PAYMENT_API_BASE_URL` and `RAZORPAY_KEY_ID`. Without it the
   `.env.example` placeholders apply, and every new quote, new warranty and payment fails with "Deploy the BizQuote
   payment backend and set PAYMENT_API_BASE_URL..." (`util/RazorpayPaymentClient.kt:1143-1151`).
4. The test login: Gradle properties `agentTestEmail` / `agentTestPassword`, read only by the debug build type
   (`app/build.gradle.kts`). The build script passes them as `ORG_GRADLE_PROJECT_*` env vars: fixed emulator-only
   values with `--emulators`, else from the `BUILD_ARGS` secret.
5. Emulator mode (`--emulators`): Gradle property `firebaseEmulatorHost=10.0.2.2` sets `BuildConfig.FIREBASE_EMULATOR_HOST`
   and disables `FirebaseInitProvider` (`app/src/debug/AndroidManifest.xml`). `MainActivity` then starts Firebase with
   project `demo-bizquote` and points Auth (9099) and Firestore (8085) at the emulators. `.env` points
   `PAYMENT_API_BASE_URL` at the local `paymentApi` (5001). Cleartext is allowed to `10.0.2.2` only, in debug builds. They cannot go through the Secrets plugin: it leaves an empty value unquoted, which breaks `BuildConfig.java`.

## Startup and sign-in

- `MainActivity.onCreate` initializes Firebase, then `BizQuoteRootApp` shows `AuthScreen` when there is no
  Firebase user, else the workspace (`MainActivity.kt:134-312`).
- Sign-in is Google only (Credential Manager), plus a silent auto sign-in on launch. There is no guest mode.
- For agent tests, debug builds with `AGENT_TEST_EMAIL` set show "Sign in as test user (debug build)"
  (testTag `agent_test_sign_in_button`). It uses Firebase email/password sign-in (the Auth emulator in emulator mode). Release builds never show it.
- A new user lands on the Quotes dashboard with a Quick Start checklist. A placeholder profile "My Business" is
  created when none exists (`ui/viewmodel/BizQuoteViewModel.kt:207-222`). The onboarding tour opens only from
  Settings > Appearance.
- Sign out: Settings > "Sign Out" > "Confirm sign-out".

## Screens

Navigation is state inside `BizQuoteAuthenticatedWorkspace`. Below 600 dp there is a bottom bar; from 600 dp
(tablet persona `lucia`) a navigation rail. Compose test tags are not exposed as resource ids, so agents and
traces find controls by visible text and contentDescription.

| Screen | Reached by | Main controls |
|---|---|---|
| Auth | Launch, signed out | "Continue with Google", test sign-in (debug), error banner |
| Quotes dashboard | Tab "Quotes" (default) | "Quotations (n)" / "Warranties (n)", search "Search quote # or customer...", status chips, "New Quote" FAB, "Create First Quotation", "Try with sample data", card menu "More actions for {no}" (Edit, Duplicate, Convert, Delete), "Download PDF", "WhatsApp", status badge |
| Quotation builder | "New Quote", Edit, Duplicate, Customers "+ Quote" | "1. Customer" (+ New Customer, picker), "Quotation # *", "Valid Until"; "2. Products & Pricing" (Select Product, "Qty *", "Unit *", "Rate (₹) *", "GST %", "+ Add Item to Quotation"); "3. Terms & Conditions"; discount presets, "Discount (₹)", "Customer Note"; "Create Quote →", "Save Draft", "Save & PDF"; "Discard unsaved changes?" dialog |
| Quotation preview | Card tap, after create | "Close Preview", 1 page / A4, "Convert Quotation to Tax Invoice", Download PDF, WhatsApp |
| Convert to invoice | Card menu or preview | "Invoice Number *", "Invoice Date *", terms picker, confirm |
| Warranties list / builder / edit / preview | Quotes > "Warranties" | Allowance card, create, search; builder sections 1-5; edit only within 7 days |
| Customers | Tab "Customers" | "+ Add New", search, "+ Quote" / "Edit" / "Del"; editor: "Customer Name *", company, phone, email, address, GST |
| Products | Tab "Products" | "+ Add New", search; editor: "Product / Service Name *", description, "Default Rate (₹) *", "GST / Tax %", "Selected / Custom Unit *", SKU |
| Settings hub | Tab "Settings" | Business Profile, PDF Branding & Signature, Terms & Conditions, Warranty Terms & Conditions, Appearance, Backup & Restore, Plans & Billing, Sign Out |
| Plans & Billing | Settings, plan chip, quota dialog | Monthly Premium ₹100, credit packs, "Pay ₹{n} with Razorpay" (agents must not pay) |
| Quota limit dialog | 11th quote in a month | Upgrade / buy credits / dismiss |

## User journeys to test

1. Install, first launch, test sign-in, reach the dashboard.
2. Add a customer, add a product (Firestore writes).
3. Create a quotation: line amount = qty × rate + qty × rate × GST%, rounded half up to 2 decimals
   (`data/Models.kt`, `CurrencyConfig.computeLineAmount`); grand total = subtotal + tax − discount.
   A new quote goes through the backend `POST /api/quotations` (Firestore rules deny client creates).
4. Preview, PDF to Downloads (local, works offline), share chooser / WhatsApp.
5. Convert to tax invoice.
6. Settings change, leave, return: persisted (SharedPreferences `bizquote_user_appearance_prefs`, per user).
7. Restart: Firebase Auth keeps the session; Firestore cache shows earlier data.
8. Offline: lists show the cache; backend calls say "Could not reach payment server..."; a Firestore stream
   failure shows "Unable to Load Data" with Retry.

## Validation rules (`util/FormValidators.kt`)

| Form | Rules |
|---|---|
| Customer | Name 2-120 required; phone 7-15 digits, only `+()- ` and digits; e-mail format; company ≤120, address ≤300, tax id ≤60 |
| Product | Name 2-120; unit 1-30 required; rate ≥ 0 and numeric; GST 0-100; SKU ≤60; description ≤400 |
| Line item | Product selected; qty > 0; unit required; rate ≥ 0; GST 0-100 |
| Quotation | Customer required; number 2-50; date formats yyyy-MM-dd, dd MMM yyyy, dd/MM/yyyy, MM/dd/yyyy; ≥1 item; discount ≥ 0 and ≤ subtotal + tax; note ≤500 |
| Invoice | Number 2-50; date required |
| Business profile | Name 2-120; prefix 1-20 required; e-mail, website, phone formats |
| Warranty | Duration 1-99 years on edit, 1-50 in the builder dialog (inconsistent) |

## Limits that affect test runs

- Free tier: 10 quotations and 5 warranties per IST calendar month per account (`data/Models.kt:1297-1306`).
  All personas share one test account, so the brief allows one new quote per agent.
- All test data goes to the production Firebase project `gen-lang-client-0178866984` (owner's decision),
  under the test account's uid only.

## Confirmed on a device

- F1: on persona `anna` (Nexus 5, Android 11, font 1.3) the sign-in button is below the fold; the first screen
  shows no control (run 49094087672 of the testers repo, `map-01/01.png`).

## Candidate defects found while reading the code (to confirm on a device)

1. "+ New Customer" in the builder saves a customer with a blank id and selects that object, so the quote may
   store `customerId = ""` (`ui/screens/QuotationsAndBuilderScreens.kt:3938-3946`). Same for "+ New Product".
2. Warranty duration limit differs between builder (1-50) and edit (1-99).
3. An offline save may stay on "Saving..." and block other saves (`_isBusy` guard), inferred from SDK behaviour.

## Existing tests

- `app/src/test`: 15 Robolectric/JUnit files, about 127 tests (startup, validators, UI flows, Razorpay,
  warranty, PDF, preferences). They also need `google-services.json` to compile.
- `app/src/androidTest`: only the template example.
- `firestore.test.js`: rules tests against the emulator. `functions/test/`: backend tests.
- No CI in this repo before this branch.
