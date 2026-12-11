# Next 6 template issues

Ready-to-build specs for `android-app-template`, ordered by expected impact on installs, retention and Pro conversion. Every spec inherits to each new app, so the work lands in the template or the shared `:core` module.

Basis: the code on `main` after #9 (`:core` merged) and the closed issues up to #39 (billing, backup, settings, safe-launch, accessibility, delete+Undo, ProGate tests, Pro prompts/consent/review). Nothing here repeats shipped work. The issue list was not readable when this was written, so before starting any item check that no open issue already covers it.

None of the six changes Room schema, backup format, billing logic, permissions, versions, workflows or secrets. Each spec says so under Do-not-touch.

Gradle check used in every spec: `./gradlew assembleDebug testDebugUnitTest lint`, with the result summary pasted in the PR body.

---

## 1. Pro screen states and feedback (conversion)

**Problem.** `ProScreen` is the conversion point of every app, but `ProViewModel.restore()` fires `billing.restore()` and shows nothing, so a user who taps "Restore purchase" cannot tell whether it worked. There is also no visible loading, "price unavailable" or "you already have Pro" state, and no test for `ProViewModel`. Silent failures here cost purchases.

**Exact behaviour.**
- `ProScreen` shows one of four states derived from existing `BillingRepository` flows: loading (entitlement cache not loaded yet, Buy disabled), ready (price from Play `formattedPrice`, Buy enabled), unavailable (no product details: short message plus Retry that calls the existing refresh), owned (Pro unlocked message, Buy and Restore hidden).
- Restore shows a snackbar: "Purchase restored" if the entitlement became Pro, otherwise "No purchase found to restore". Both are new strings in `strings.xml`.
- No new billing calls; the screen only reads and reports what `BillingRepository` already exposes. If a result the UI needs is not exposed, add a read-only accessor and flag it in the PR.
- Existing GA4 events are unchanged. Copy follows CLAUDE.md: no connectivity claims, no prices in strings (price comes from Play).

**Acceptance criteria.**
- The four states render as above; Restore always gives visible feedback.
- Buy is disabled until the entitlement has loaded.
- `./gradlew assembleDebug testDebugUnitTest lint` is green.

**Tests.**
- `ProViewModelTest`: restore with and without an owned entitlement emits the matching event; state mapping for loading, ready, unavailable and owned using the existing fake `BillingGateway`.
- `ProScreenTest` (Robolectric + `createComposeRule()`, like `ProGateTest`): each state shows the expected nodes; Buy is disabled while loading.

**Do-not-touch.** `PlayBillingGateway`, purchase flow, product ids, acknowledge/retry logic, Play Billing version, Room, backup, permissions, versions, workflows, secrets.

---

## 2. Crash-safe data writes in Home and Settings (crash-safety)

**Problem.** `HomeViewModel.addItem`, `deleteItem`, `undoDelete` and the Settings backup import/export call into Room and SAF streams. A thrown `SQLiteException`, `IOException` (disk full, revoked URI) or `SecurityException` inside `viewModelScope.launch` crashes the app, and Crashlytics gets a fatal for something the user could simply retry. `launchSafely` (#25) already covers external intents only.

**Exact behaviour.**
- Wrap each repository/DAO call made from `HomeViewModel` and `SettingsViewModel` write paths in a shared helper (for example `suspend fun <T> runCatchingNonFatal(analytics, block): Result<T>` in `util/`) that rethrows `CancellationException`, records any other exception through `Analytics.recordNonFatal`, and returns a failure.
- On failure the ViewModel emits a one-shot error event and the screen shows a snackbar with a new string "Something went wrong. Please try again." No data is changed on failure beyond what the DAO already rolled back.
- Success paths and existing events (`Deleted`, export/import events) behave exactly as today.

**Acceptance criteria.**
- A throwing DAO or backup stream no longer crashes; a snackbar appears and a non-fatal is recorded.
- `CancellationException` is never swallowed.
- `./gradlew assembleDebug testDebugUnitTest lint` is green.

**Tests.**
- Helper unit test: success, ordinary failure records a non-fatal, cancellation is rethrown and not recorded.
- `HomeViewModelTest`: a DAO that throws on insert/delete yields the error event and a recorded non-fatal, with no exception escaping the scope.
- `SettingsViewModelTest`: export and import with a throwing stream yield the error event.

**Do-not-touch.** Room entities, schema, migrations, DAO queries, `BackupRepository` format and size limits, billing, permissions, versions, workflows, secrets.

---

## 3. Navigation and startup smoke tests (test coverage)

**Problem.** `AppNavHost`, `MainViewModel`, `MainActivity` wiring and the Settings and Pro screens have no UI-level tests. A broken route, a missing Hilt binding or a crash on first composition would only show up on a device, and every new app copies this wiring.

**Exact behaviour.** No production behaviour change. Add JVM tests (Robolectric, `createComposeRule()` or `ActivityScenario`) that:
- compose `AppNavHost` with fake dependencies and navigate Home → Settings → back and Home → Pro → back, asserting each destination's title or a known test node;
- assert the system back button returns to Home and does not leave the app from Settings or Pro;
- build the Hilt graph for the template (use the existing test setup if present, otherwise `HiltAndroidRule` with `@TestInstallIn` replacing billing and analytics with fakes) and assert `MainViewModel` initialises without throwing.
If a screen needs a test tag or `testTag` for stability, add it without changing visible UI.

**Acceptance criteria.**
- The new tests run in `./gradlew testDebugUnitTest` with no emulator.
- Production code changes are limited to test tags or `internal` visibility.
- `./gradlew assembleDebug testDebugUnitTest lint` is green.

**Tests.** The deliverable is the tests: `AppNavHostTest` (navigation and back), `MainViewModelTest` or a Hilt graph test (startup).

**Do-not-touch.** Feature behaviour, strings, `:core` public API, Room, billing, permissions, versions, workflows, secrets. Do not rename the package; the tests must keep passing after `scripts/new-app.sh` (see how `CoreIsolationTest` handles that).

---

## 4. `InAppUpdate` testability and failure coverage (crash-safety, test coverage)

**Problem.** `InAppUpdate` talks to the Play `AppUpdateManager` directly, so none of its states can be tested: a registered listener that is never unregistered (`check()` registers it on every call, `release()` is the only unregister), a failed `startUpdateFlowForResult`, and the DOWNLOADED state surfacing the "Restart" action. It runs in every app at launch, so a regression here is a launch-time crash across the portfolio.

**Exact behaviour.**
- Inject the manager: the constructor takes an `AppUpdateManager?` provider with the current `AppUpdateManagerFactory.create(activity)` as the default, so `MainActivity` code is unchanged.
- `check()` registers the install listener only once per instance, however many times it is called.
- `release()` is called from the activity's `onDestroy` (or a lifecycle observer) if it is not already.
- Behaviour for users is otherwise unchanged: flexible flow, no new UI, no analytics change except the existing `onError` path.

**Acceptance criteria.**
- With a fake manager, every branch below is covered and none throws.
- No listener leak after `release()`.
- `./gradlew assembleDebug testDebugUnitTest lint` is green.

**Tests.** `InAppUpdateTest` with a fake `AppUpdateManager`: update available starts the flexible flow; already DOWNLOADED sets `readyToInstall`; download event sets `readyToInstall`; `startUpdateFlowForResult` throwing calls `onError` and does not crash; repeated `check()` registers one listener; `release()` unregisters it; manager creation failure leaves `check()` a no-op.

**Do-not-touch.** Update policy (flexible only), Play Core dependency versions, billing, Room, permissions, versions, workflows, secrets.

---

## 5. Shared-string and locale lint guard in `:core` (polish, retention)

**Problem.** `docs/NEW_APP.md` asks every app to add each `core_*` string to every locale it ships, and to mark new locales NEEDS NATIVE REVIEW, but nothing enforces it. An app that adds `values-hi` and forgets a `core_*` key silently shows English in the Pro sheet and review text, or fails lint late. Prompt copy also must not contain banned terms (countdowns, "limited time", "% off", prices, ads).

**Exact behaviour.** Test-only plus a short doc note; no runtime change.
- A JVM unit test in `:core` scans `core/src/main/res/values*/strings.xml`: every key in the default `values/strings.xml` exists in every other locale directory present, and placeholders (`%1$s`, `%d`) match per key.
- A second test scans the same files for banned copy: "limited time", "% off", "countdown", currency symbols or digits followed by a currency code, and the word "ads".
- Add a short "String guard" paragraph to `docs/NEW_APP.md` section "Pro prompts, consent and review".
- With only the default locale present the tests pass trivially.

**Acceptance criteria.**
- Tests fail with a message naming the missing key and locale, or the offending string.
- The tests pass on current `main`.
- `./gradlew assembleDebug testDebugUnitTest lint` is green.

**Tests.** The tests above, plus a fixture-based test that feeds the checker a deliberately broken in-memory resource set and asserts it reports the failure.

**Do-not-touch.** Existing string values and keys, `:core` public API, `ProPromptContent`, billing, Room, permissions, versions, workflows, secrets.

---

## 6. Template Pro placeholders replaced by a documented sample (polish, Pro conversion)

**Problem.** The Pro screen ships "Feature one (placeholder)" strings (`pro_feature_1..3`) and a `// Placeholder feature list: replace per app` comment. New apps that forget to replace them can ship placeholder text to the Play Store. Nothing flags it before release.

**Exact behaviour.**
- Keep the three feature strings but make them neutral sample benefits that cannot be mistaken for finished copy, and move the list into a small data source (`proFeatures()` returning string resource ids) so apps change one place.
- Add a unit test that fails if any `pro_feature_*` string still contains the word "placeholder" **only when** the app is not the template itself (detect via `applicationId` not equal to `com.postpole.template`, so the template build stays green and new apps get the guard after `scripts/new-app.sh`). Confirm how `new-app.sh` rewrites the package so the check keeps working, and handle the dry-run case like `CoreIsolationTest`.
- Add one line to `docs/NEW_APP.md` step 3 or a new step telling the maintainer to replace the Pro feature copy, with no prices, no countdowns and no connectivity claims.

**Acceptance criteria.**
- The template builds and its tests pass unchanged.
- After running `scripts/new-app.sh` on a copy, `testDebugUnitTest` fails with a clear message until the placeholder strings are replaced.
- `./gradlew assembleDebug testDebugUnitTest lint` is green.

**Tests.** `ProFeatureCopyTest` (template passes; simulated non-template id with placeholder text fails; replaced text passes). Verify the `new-app.sh` behaviour manually and describe it in the PR.

**Do-not-touch.** `scripts/new-app.sh` logic beyond what the test needs (if it must change, flag it in the PR), billing, product ids, Room, permissions, versions, workflows, secrets.
