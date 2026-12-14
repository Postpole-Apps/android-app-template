# Next 6 template issues

Six self-contained, ready-to-build issues. One issue = one branch `issue-<number>` = one PR to `main`.

Scope notes:
- Not duplicates of open #41 (`:core` store/consent restart tests), #42 (SafeLaunch tests), #43 (200% font layouts), #44 (backup restore validation) or #51 (Settings UI tests).
- Every issue below shares these rules, repeated in each **Do not touch** section: no `versionCode`/`versionName` changes, no `.github/workflows` changes, no secrets, one PR from up-to-date `main` with `Closes #<issue>`, no stacking on other branches.
- The only data message in any copy is "your data is stored on your device". No connectivity claims.

---

## 1. Store-readiness check for placeholder config (store readiness)

**Problem.** `app_config.xml` ships `privacy_policy_url = https://example.com/privacy` and `support_email = support@example.com`. A new app can reach Play review with these placeholders, which gets the listing rejected (invalid privacy policy). Nothing flags it.

**Exact behaviour.**
- Add a JVM unit test that reads `privacy_policy_url` and `support_email` and checks they are well formed (`https` URL with a host; email with one `@`).
- Placeholders (`example.com`) are allowed in the template itself but the test reports a clear message when run with `-PstoreReady=true`, which fails on any `example.com` value. Default runs stay green.
- Document the flag in `docs/NEW_APP.md` under a "Before you publish" checklist that also lists the data-safety notes: GA4 and Crashlytics collect usage and crash data, Ad ID is collected, data entered by the user stays on the device.

**Acceptance criteria.**
- Default `testDebugUnitTest` passes on the bare template.
- With `-PstoreReady=true` the test fails while placeholders remain, and passes with real values.
- The checklist is in `docs/NEW_APP.md`.
- `./gradlew assembleDebug testDebugUnitTest lint` is green.

**Tests.** `AppConfigTest` for URL and email validation, including a malformed URL (`http://`, no host) and an email without `@`.

**Do not touch.** `versionCode`/`versionName`, `.github/workflows`, secrets, manifest and permissions, AD_ID settings. One PR, no stacking.

---

## 2. Screenshot-ready debug seed data (store readiness)

**Problem.** Store screenshots need a Home screen with realistic items, but a fresh install is empty and each app author inserts rows by hand.

**Exact behaviour.**
- In `debug` source set only, add a `DebugSeeder` that inserts 8 sample items when launched with the intent extra `seed_demo=true` (`adb shell am start -n <id>/.MainActivity --ez seed_demo true`).
- It does nothing if the table already has rows, and never exists in release builds (source set `src/debug`).
- Document the command in `docs/NEW_APP.md` under "Screenshots".

**Acceptance criteria.**
- Release build contains no seeder class.
- Seeding twice does not duplicate rows.
- Titles stay under the 500-character limit (`BackupRepository.MAX_TITLE_CHARS`).
- `./gradlew assembleDebug testDebugUnitTest lint` is green.

**Tests.** Robolectric test with an in-memory Room database: empty table gets 8 rows, a second call adds none, existing user data is untouched.

**Do not touch.** Room schema and `app/schemas`, backup format, manifest and permissions, `versionCode`/`versionName`, `.github/workflows`, secrets. One PR, no stacking.

---

## 3. Pro trigger plumbing: one place to qualify a Pro prompt trigger (Pro/premium)

**Problem.** `HomeViewModel.addItem` already calls `ProPromptPolicy.qualify(TemplateProTrigger.ITEMS_MILESTONE)` inline, once the item count reaches the `ITEMS_THRESHOLD` remote-config value (default 10, range 5-25). There is no shared, tested seam in `app` for this, so each app wires triggers differently, and a throwing `qualify` call inside `viewModelScope.launch` can crash the app.

**Exact behaviour.**
- Add `ProTriggers` in `app` (Hilt singleton) with `suspend fun qualify(trigger: ProPromptTriggerDef)` that forwards to `ProPromptPolicy.qualify`, skips when the user is already Pro (`ProAccess.PRO_OWNER`), and catches non-cancellation exceptions, recording a non-fatal through `Analytics`.
- Replace the inline `policy.qualify(...)` call in `HomeViewModel` with `ProTriggers`, keeping the existing `ITEMS_THRESHOLD` rule (the only template trigger; apps add more).
- Document in `docs/NEW_APP.md` how to add a trigger.

**Acceptance criteria.**
- No call when Pro is active; one forward per milestone; a throwing policy does not crash and records one non-fatal.
- `CancellationException` is rethrown.
- No change to existing event names or to the policy's rules.
- `./gradlew assembleDebug testDebugUnitTest lint` is green.

**Tests.** Unit tests with fakes: Pro user skipped, non-Pro forwarded once, throwing policy handled, cancellation propagates; `HomeViewModelTest` for the threshold case.

**Do not touch.** `PlayBillingGateway`, `BillingRepository` logic, Billing Library version, product IDs, `:core` prompt rules, `versionCode`/`versionName`, `.github/workflows`, secrets. One PR, no stacking.

---

## 4. Ads/consent safety: no ad or tracking call before consent is resolved (ads/consent plumbing)

**Problem.** The template includes UMP consent in `:core`, but nothing guards future ad code. An app that adds ads and initializes the SDK before consent is known risks a policy violation. The guard should exist before any app adds ads.

**Exact behaviour.**
- Add `AdsGate` in `:core` exposing `canRequestAds: StateFlow<Boolean>`, true only after the consent flow reports `canRequestAds()`. It defaults to false, and false if the consent callback fails or never arrives.
- Add a short "Adding ads safely" section to `docs/NEW_APP.md`: initialize the ads SDK only when `canRequestAds` is true; the privacy options row stays reachable.
- No ads SDK is added to the template and no dependency changes.

**Acceptance criteria.**
- Default is false; becomes true only on a positive consent result; stays false on error or timeout.
- `:core` still has no dependency on `app` (`CoreIsolationTest` passes).
- AD_ID permission and Ad ID collection stay ON; no `tools:node="remove"` is added.
- `./gradlew assembleDebug testDebugUnitTest lint` is green.

**Tests.** `:core` unit tests with a fake consent source: not-required-yet, granted, denied, error, and callback never fired. `ManifestPermissionsTest` still passes.

**Do not touch.** AD_ID permission and Ad ID collection, manifest permissions, billing, `versionCode`/`versionName`, `.github/workflows`, secrets. One PR, no stacking.

---

## 5. Crash-safe ViewModel actions: Home add/delete/undo and Settings export/import (crash-safety)

**Problem.** `HomeViewModel` and `SettingsViewModel` call Room and the backup repository inside `viewModelScope.launch`. A database or I/O exception there is uncaught and crashes the app. The app start path is already safe (#47), but user actions are not.

**Exact behaviour.**
- Wrap Room and backup calls in the ViewModels so non-cancellation exceptions are recorded as a non-fatal through `Analytics` and surfaced as a one-shot UI message ("Something went wrong. Please try again.") as a localizable string.
- `CancellationException` is never swallowed.
- Success paths and existing messages stay unchanged.

**Acceptance criteria.**
- A throwing DAO or backup repository does not crash; one non-fatal is recorded and the message state is set once.
- The message is consumed after being shown and does not reappear after rotation.
- `./gradlew assembleDebug testDebugUnitTest lint` is green.

**Tests.** `HomeViewModelTest` and `SettingsViewModelTest` with throwing fakes: no crash, one non-fatal, message set then cleared; a cancellation test.

**Do not touch.** Room schema, backup format and its validation (see open #44), `PlayBillingGateway`/`BillingRepository`, permissions, `versionCode`/`versionName`, `.github/workflows`, secrets. One PR, no stacking.

---

## 6. Accessibility: semantics for the Home list and Pro screen (accessibility)

**Problem.** `HomeScreenAccessibilityTest` covers parts of Home, but list rows, the delete/undo flow and the Pro screen have no TalkBack-focused checks. Unlabelled icons and missing state descriptions make the app unusable for screen reader users and risk Play pre-launch report warnings. Large font layouts are a separate issue (#43) and out of scope here.

**Exact behaviour.**
- Every icon button on Home and Pro has a localized `contentDescription` that names the action and, for list rows, the item (for example "Delete <title>").
- The undo snackbar is announced (live region or default snackbar semantics) and its action is reachable.
- Section headings in Settings and Pro are marked `heading()`.
- Decorative icons use `contentDescription = null`.
- No visual change.

**Acceptance criteria.**
- No clickable element on Home or Pro lacks a label or text.
- Touch targets are at least 48dp.
- `./gradlew assembleDebug testDebugUnitTest lint` is green, with no new lint accessibility warnings.

**Tests.** Robolectric Compose tests extending `HomeScreenAccessibilityTest` style: all clickable nodes have a label, the delete action names the item, headings are exposed, and touch targets are at least 48dp.

**Do not touch.** Behaviour and business logic, billing, Room, backup, permissions, `versionCode`/`versionName`, `.github/workflows`, secrets. One PR, no stacking.
