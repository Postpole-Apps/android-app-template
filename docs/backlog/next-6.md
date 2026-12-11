# Next 6 template issues

Ordered by expected impact on installs, retention and Pro conversion. One issue = one branch = one PR to `main`.

Scope notes:
- Based on `main` after #9 (`:core`) and the closed work (billing, backup, a11y, safe launch, delete/undo, settings tests, Pro prompt).
- None of these change the Room schema, backup format, billing or permissions, so nothing is flagged.
- The issue list could not be queried while writing this. Check that none of these is already open before starting one.
- Every spec's acceptance criteria include: `./gradlew assembleDebug testDebugUnitTest lint` is green, with the summary pasted in the PR body.

---

## 1. Crash-safe app start and session scopes (crash-safety)

**Problem.** `TemplateApp.logLaunch()` launches on a `CoroutineScope(SupervisorJob() + Dispatchers.Default)` with no exception handler and calls `dataStore.edit` inside it. A DataStore `IOException` (full disk, corrupt file) is an uncaught coroutine exception and kills the app on every cold start. The same applies to the `sessionScope` calls into `ProPromptPolicy`. A crash at start costs installs and ratings before the user sees anything.

**Exact behaviour.**
- Add a small helper in `:core` (for example `core/.../safety/SafeScope.kt`) that builds a `CoroutineExceptionHandler`. It calls `CoreAnalytics.recordNonFatal(throwable)` and swallows the error.
- Use it for both scopes in `TemplateApp`. Wrap the `dataStore.edit` in `logLaunch` so a failure skips only the `first_launch` event.
- `CancellationException` is never reported or swallowed.
- With no failure, behaviour is unchanged: `app_open` once per start, `first_launch` once per install.

**Acceptance criteria.**
- A failing DataStore write or a throwing `ProPromptPolicy` call on startup does not crash and records one non-fatal.
- `first_launch` and `app_open` behave as before on the happy path.
- `./gradlew assembleDebug testDebugUnitTest lint` is green.

**Tests.**
- `:core` unit test for the handler: reports a normal exception once, ignores `CancellationException`.
- Unit test (fake `Analytics`, throwing DataStore): the launch logic does not propagate the error and still logs `app_open`.

**Do not touch.** Room schema, `PlayBillingGateway`/`BillingRepository`, manifest/permissions, `versionCode`/`versionName`, workflows, `google-services.json`.

---

## 2. Cap item title length in the add dialog (data-loss polish)

**Problem.** `BackupRepository.parse` rejects titles over `MAX_TITLE_CHARS` (500) with "Item title too long", but `AddItemDialog` and `HomeViewModel.addItem` only check for blank. A user can save a longer title, export it, then fail to restore their own backup. Losing a backup is the worst retention event for an app that stores data on the device.

**Exact behaviour.**
- `HomeViewModel.addItem` truncates after trimming (preferred) or rejects over-long input. Document the choice in the KDoc. Reuse `BackupRepository.MAX_TITLE_CHARS`, not a second constant.
- `AddItemDialog` ignores input past the limit and shows a counter only when near it.
- No change to the backup format, parsing or limits.

**Acceptance criteria.**
- No item can be created whose title makes a JSON export fail to re-import.
- Existing items are untouched.
- `./gradlew assembleDebug testDebugUnitTest lint` is green.

**Tests.**
- `HomeViewModelTest`: a 600-character title is stored as at most 500 characters, a 500-character title is stored as is, a blank title is still ignored.
- `BackupRoundTripTest`: an item added through the view model at maximum length round-trips through export then import.
- Compose test: the dialog field does not grow past the limit.

**Do not touch.** `FORMAT_VERSION`, JSON/CSV layout, `Item` entity and Room schema, billing, permissions.

---

## 3. Settings screen UI tests (test coverage)

**Problem.** `HomeScreen` and `ProGate` have Robolectric Compose tests and `SettingsViewModel` is covered, but `SettingsScreen` has no UI test. It holds the import confirmation (destructive: replaces all data), the theme and currency dialogs, the Pro and Restore rows, and the privacy options row. A regression here ships unnoticed to every app made from the template.

**Exact behaviour.** Tests only. If needed, extract a state-driven `SettingsContent` from `SettingsScreen` to test without Hilt, as `HomeContent` is split from `HomeScreen`. No visible change.

**Acceptance criteria.**
- Tests cover: the theme dialog selects a mode and closes; import shows the confirmation and Cancel leaves data unchanged; the confirmation survives rotation (`pendingImport` is saved); "Upgrade to Pro" shows when not Pro and "Pro active" when Pro; the privacy options row shows only when required; clickable rows have a 48dp minimum touch target.
- `./gradlew assembleDebug testDebugUnitTest lint` is green.

**Tests.** Robolectric + Compose tests in `app/src/test/.../ui/settings/SettingsScreenTest.kt`, set up like `HomeScreenAccessibilityTest`.

**Do not touch.** Production behaviour, strings, billing, backup code, permissions, workflows.

---

## 4. Move crash-safe launch helpers into `:core` (shared building block)

**Problem.** `launchSafely`, `launchSafelyOrToast` and `startExternalActivity` live in `app/.../util/SafeLaunch.kt`. Every new app needs them, but `:core` (which already owns consent, review and the Pro prompt) does not, so apps that diverge from the template re-implement them or miss later fixes.

**Exact behaviour.**
- Move the three functions to `:core` (package `com.postpole.core.util`). Add the `no_app_to_handle` string to `core/src/main/res/values/strings.xml`, with no duplicate in the app.
- Update call sites (`SettingsScreen` and any others).
- Behaviour is identical: `ActivityNotFoundException` and `SecurityException` become a failure result, and the toast shows only when nothing can handle the request.
- `CoreIsolationTest` keeps passing (`:core` must not depend on `app`).

**Acceptance criteria.**
- No `SafeLaunch.kt` left in `app`. The `:core` README documents the helpers.
- The `new-app.sh` dry run still produces a building app.
- `./gradlew assembleDebug testDebugUnitTest lint` is green.

**Tests.** Move `SafeLaunchTest` to `:core` with all its cases (success, `ActivityNotFoundException`, `SecurityException`, toast only on failure).

**Do not touch.** Manifest and permissions, billing, Room, `new-app.sh` beyond what the move strictly needs, versions, workflows.

---

## 5. Share and rate rows in Settings (installs, ratings)

**Problem.** The only growth levers in the template are the in-app review prompt and word of mouth, yet Settings has no way to rate or share. Users who like the app but were never prompted have nowhere to go.

**Exact behaviour.** In the About section of `SettingsScreen` add two rows:
- "Rate this app" opens `market://details?id=<applicationId>`, falling back to `https://play.google.com/store/apps/details?id=<applicationId>`.
- "Share this app" opens the system share sheet with the app name and the Play Store link.
- Both go through `startExternalActivity` (its `:core` version after item 4), so a missing handler shows the toast and never crashes.
- Log `rate_app_tap` and `share_app_tap` through the existing `Analytics` wrapper, with the names added to `AnalyticsEvents`.
- Strings are localizable resources. Copy makes no connectivity claims.

**Acceptance criteria.**
- Both rows are visible, have 48dp touch targets, and never crash on a device with no Play Store or share target.
- No new permission. If a manifest `<queries>` entry would be needed, stop and comment on the issue.
- `./gradlew assembleDebug testDebugUnitTest lint` is green.

**Tests.**
- Unit test for the intent builders (market first, https fallback, share text).
- Compose test: tapping each row fires its callback and logs the event with a fake `Analytics`.
- `ManifestPermissionsTest` still passes.

**Do not touch.** Permissions, billing, the review policy in `:core`, Room, versions, workflows.

---

## 6. Pro screen and purchase-state UI tests (Pro conversion, test coverage)

**Problem.** Pro conversion depends on `ProScreen` behaving correctly in every billing state: loading, price available, price unavailable, already Pro, pending, error. `BillingRepositoryTest` covers the repository, but the screen and `ProViewModel` lack UI-level coverage, so a wording, button-state or error-handling change can silently break the only revenue path.

**Exact behaviour.** Tests, plus (only if required) a split of `ProScreen` into a stateless `ProContent`, as with `HomeContent`. No visible change and no change to billing logic.

**Acceptance criteria.**
- Tests cover: the buy button is disabled while loading or with no price, and shows the localized price when available; the Pro-active state hides the buy button; an error message is shown and the button is usable again; Restore calls the restore action; the buy button has a 48dp minimum touch target and text or a content description for TalkBack.
- `./gradlew assembleDebug testDebugUnitTest lint` is green.

**Tests.** `ProScreenTest` (Robolectric + Compose) and `ProViewModelTest` with a fake `BillingGateway`, modelled on `ProGateTest` and `BillingRepositoryTest`.

**Do not touch.** `PlayBillingGateway`, `BillingRepository` logic, Billing Library version, product IDs, offer tokens, permissions, Room, workflows.
