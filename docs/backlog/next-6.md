# Next 6 template issues

Six self-contained, ready-to-build issues, refreshed after the earlier backlog (store-readiness check, debug seeder, `ProTriggers`, crash-safe ViewModels, accessibility semantics and 200% font layouts) shipped. One issue = one branch `issue-<number>` = one PR to `main`.

Scope notes:
- Not duplicates of open #42 (SafeLaunch tests), #51 (Settings UI tests) or #61 (`AdsGate` consent plumbing), or of anything already merged.
- Every issue below shares these rules, repeated in each **Do not touch** section: no `versionCode`/`versionName` changes, no `.github/workflows` changes, no secrets, one PR from up-to-date `main` with `Closes #<issue>`, no stacking on other branches.
- The only data message in any copy is "your data is stored on your device". No connectivity claims.
- AD_ID permission and Ad ID collection stay ON; never add `tools:node="remove"` for them.

---

## 1. Pro screen state coverage: owned, pending, unavailable, error (Pro/premium)

**Problem.** `BillingRepository` tracks owned, pending and failed purchases, but `ProScreen` is only tested for accessibility and large fonts. Nothing proves each billing state renders the right content, so a refactor could show a Buy button to an owner or hide a pending purchase.

**Exact behaviour.**
- Add Robolectric Compose tests for `ProScreen` driven by a fake `BillingGateway`/`ProViewModel` state. No production behaviour change unless a test exposes a bug; any fix stays inside `ProScreen`/`ProViewModel`.
- Cover: product loaded and not owned (price shown, Buy enabled), owned (no Buy, "you have Pro" state), purchase pending (message shown, Buy not granting Pro), product unavailable (retry or clear message, no crash), purchase error message shown once.
- Prices come from Play `formattedPrice`; the tests assert no hard-coded price in strings.

**Acceptance criteria.**
- Each of the five states has at least one test asserting visible text and whether the Buy action exists.
- No change to product IDs, billing flow or Pro entitlement logic.
- `./gradlew assembleDebug testDebugUnitTest lint` is green.

**Tests.** New `ProScreenStatesTest` in `app/src/test/.../ui/pro/` next to `ProScreenAccessibilityTest`, reusing its fakes.

**Do not touch.** `PlayBillingGateway`, `BillingRepository` logic, Billing Library version, product IDs, `:core` prompt rules, `versionCode`/`versionName`, `.github/workflows`, secrets. One PR, no stacking.

---

## 2. Auto-backup rules are tested and documented (store readiness)

**Problem.** `res/xml/data_extraction_rules.xml` decides what Android backs up and transfers to a new device. A new app that adds files or DataStore keys can silently back up the Pro flag or other state that should be re-verified through Play. Nothing checks the rules, and Play data-safety answers depend on them.

**Exact behaviour.**
- Add a JVM test that parses `data_extraction_rules.xml` and the manifest and asserts: the rules file is referenced from the manifest, the Pro entitlement cache (the DataStore file or key holding it) is excluded from cloud backup and device transfer, and no rule uses an `include` that is broader than the Room database.
- Add a short "Backup and restore" note to `docs/NEW_APP.md`: what is backed up, why the entitlement is re-checked from Play on start, and the sentence "your data is stored on your device".
- Change the rules file only if the test shows the entitlement is currently included.

**Acceptance criteria.**
- The test fails if the entitlement cache becomes backup-eligible.
- The note is in `docs/NEW_APP.md`.
- `./gradlew assembleDebug testDebugUnitTest lint` is green.

**Tests.** `BackupRulesTest`, modelled on `ManifestPermissionsTest`, with a case for a missing rules reference.

**Do not touch.** AD_ID permission and Ad ID collection, other manifest permissions, Room schema and `app/schemas`, backup file format, `versionCode`/`versionName`, `.github/workflows`, secrets. One PR, no stacking.

---

## 3. InAppUpdate never crashes and is covered by tests (crash-safety)

**Problem.** `InAppUpdate` wraps the Play Core update manager and is called from the activity lifecycle. It has no tests. A failed update check, a dismissed flow or a call after `release()` must never crash the app.

**Exact behaviour.**
- Put the Play update manager behind a small interface so a fake can drive it in JVM tests.
- `check()` swallows non-cancellation failures (recording a non-fatal through `Analytics`), does nothing when no update is available, and does nothing after `release()`.
- `completeUpdate()` is a no-op when nothing is downloaded.
- `CancellationException` is never swallowed.

**Acceptance criteria.**
- Update available, none available, check failure, user cancels, `release()` then `check()`, and `completeUpdate()` with nothing downloaded each have a test.
- A failure records exactly one non-fatal and does not throw.
- No visible behaviour change on the success path.
- `./gradlew assembleDebug testDebugUnitTest lint` is green.

**Tests.** `InAppUpdateTest` with a fake update manager and `NoOp`/recording `Analytics`.

**Do not touch.** Billing, Room, permissions, update policy (flexible vs immediate), `versionCode`/`versionName`, `.github/workflows`, secrets. One PR, no stacking.

---

## 4. Per-app language support scaffold (store readiness)

**Problem.** New apps ship in several locales (the `:core` strings already carry NEEDS NATIVE REVIEW markers), but the template declares no supported locales. Without `res/xml/locales_config.xml` Android 13+ shows no per-app language entry, and there is no check that every locale has every string.

**Exact behaviour.**
- Add `res/xml/locales_config.xml` listing `en`, reference it with `android:localeConfig` on the `<application>` element, and add `resourceConfigurations`/`androidResources.localeFilters` for the same list in `app/build.gradle.kts`.
- Add a JVM test that, for every `values-<locale>` directory present, fails if a string from `values/strings.xml` is missing, and that the locale list in `locales_config.xml` matches the directories (plus `en`).
- Document in `docs/NEW_APP.md` how to add a locale (directory, config entry, NEEDS NATIVE REVIEW note, `core_*` strings too).

**Acceptance criteria.**
- Bare template (English only) passes the test.
- Adding a locale directory with a missing string, or without a config entry, fails it.
- Lint reports no new missing-translation or locale warnings.
- `./gradlew assembleDebug testDebugUnitTest lint` is green.

**Tests.** `LocaleConfigTest` using temporary resource directories for the failing cases.

**Do not touch.** Existing string values and copy, permissions, AD_ID settings, `versionCode`/`versionName`, `.github/workflows`, secrets. One PR, no stacking.

---

## 5. Theme contrast across Home, Settings and Pro (accessibility)

**Problem.** `PromptContrastTest` only covers the Pro prompt UI. Light, dark and dynamic-colour themes are never checked for text and icon contrast on the app's own screens, so a theme tweak can ship unreadable text. Semantics (#63) and large fonts (#43) are done and out of scope.

**Exact behaviour.**
- Add a JVM test that takes the static light and dark `ColorScheme` values from `Theme.kt` and asserts WCAG contrast of at least 4.5:1 for `onSurface`/`surface`, `onSurfaceVariant`/`surface`, `onPrimary`/`primary`, `onError`/`error` and `onPrimaryContainer`/`primaryContainer`, and at least 3:1 for `primary`/`surface` (icons and outlines).
- Reuse the contrast helper from `PromptContrastTest` (move it to a shared test util if needed).
- Any failing pair is fixed by adjusting the colour in `Theme.kt`, keeping the brand look as close as possible.

**Acceptance criteria.**
- Both light and dark schemes pass every pair.
- Dynamic colour is not asserted (system-provided).
- No layout or behaviour change.
- `./gradlew assembleDebug testDebugUnitTest lint` is green.

**Tests.** `ThemeContrastTest` with one assertion message per pair naming the scheme and pair.

**Do not touch.** Behaviour and business logic, billing, Room, backup, permissions, `versionCode`/`versionName`, `.github/workflows`, secrets. One PR, no stacking.

---

## 6. Home survives process death (crash-safety)

**Problem.** Android can kill the app in the background and recreate it. Any transient Home state (a one-shot message, a pending delete awaiting Undo, an in-progress add field) held only in memory is lost or, worse, leaves the UI inconsistent after recreation. Nothing tests recreation.

**Exact behaviour.**
- Identify the transient state in `HomeViewModel` and keep user-visible pieces (draft text of the add field, selected sort or filter if any) in `SavedStateHandle`. Data already in Room is not duplicated.
- A pending Undo is not restored after process death; the delete is simply final, and nothing crashes.
- One-shot messages are not replayed after recreation.

**Acceptance criteria.**
- After recreating the ViewModel from a saved `SavedStateHandle`, the draft text is restored and no stale message or Undo appears.
- Rotation (activity recreation) keeps the draft.
- No change to the Room schema or existing messages.
- `./gradlew assembleDebug testDebugUnitTest lint` is green.

**Tests.** `HomeViewModelTest` additions that build a second ViewModel from the first one's saved state; a Robolectric `ActivityScenario.recreate()` test for the Home screen.

**Do not touch.** Room schema and `app/schemas`, backup format, billing, permissions, `versionCode`/`versionName`, `.github/workflows`, secrets. One PR, no stacking.
