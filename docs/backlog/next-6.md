# Next 6 template issues

Six self-contained, ready-to-build issues drawn from the README, `CLAUDE.md` and the current code. One issue = one branch `issue-<number>` = one PR to `main`.

Scope notes:
- Not duplicates of open #42 (SafeLaunch tests), #51 (Settings screen UI tests) or #61 (`AdsGate` consent guard).
- Items already shipped in earlier backlog rounds (`ProTriggers`, crash-safe ViewModel actions, `DebugSeeder`, `AppConfigTest`, heading and a11y semantics, large-font layout tests) are not repeated.
- Every issue shares these rules, repeated in each **Do not touch** section: no `versionCode`/`versionName` changes, no `.github/workflows` changes, no secrets or `google-services.json`, one PR from up-to-date `main` with `Closes #<issue>`, no stacking on other branches.
- Run Gradle only as `./gradlew <tasks>` from the repo root (no `cd`, no pipes, no absolute paths).
- The only data message in any copy is "your data is stored on your device". No connectivity claims.

---

## 1. Room migration test harness before the first schema change (crash-safety)

**Problem.** `AppDatabase` is at version 1 with `exportSchema = true` (`app/schemas/.../1.json`), and there is no migration test setup. The first app that bumps the version will either ship without a migration (crash on update, or lost data if `fallbackToDestructiveMigration` is added to "fix" it) or write the harness under time pressure.

**Exact behaviour.**
- Add the Room testing dependency (`androidx.room:room-testing`, via the version catalog, `testImplementation` only) and expose `app/schemas` as test assets so `MigrationTestHelper` can read it under Robolectric.
- Add `MigrationTest` that opens a database at version 1, inserts rows, runs `runMigrationsAndValidate` to the current version with the migrations registered in `AppDatabase`, and checks the rows survive.
- Add a guard test that fails if the `@Database` version has no exported schema JSON, or if a version above 1 has no registered `Migration` from the previous version.
- Document in `docs/NEW_APP.md` ("Changing the schema"): bump the version, add a `Migration`, commit the new schema JSON, never use `fallbackToDestructiveMigration`.
- No schema or version change in this issue.

**Acceptance criteria.**
- Tests pass on the bare template (version 1, no migrations).
- Adding a version-2 schema without a migration makes the guard test fail with a clear message.
- `./gradlew assembleDebug testDebugUnitTest lint` is green.

**Tests.** `MigrationTest` (v1 to current, data preserved) and the schema-guard test.

**Do not touch.** The `Item` entity, `AppDatabase` version, existing `app/schemas` files, backup format, billing, permissions, `versionCode`/`versionName`, `.github/workflows`, secrets. One PR, no stacking.

---

## 2. Pro screen state tests: loading, unavailable, error and active (Pro/premium)

**Problem.** `ProGateTest` and `ProScreenAccessibilityTest` cover gating, headings and semantics, but the states a buyer actually meets are not asserted: price still loading, product unavailable (`pro_unavailable`), purchase error and launch-failed messages, purchase pending, and Pro already active. A regression in any of them ships to every app made from the template and hurts conversion.

**Exact behaviour.**
- Tests only. If needed, extract a state-driven `ProContent` from `ProScreen` (as `HomeContent` is split from `HomeScreen`) so it can be tested without Hilt. No visible change.
- Cover with fake state: the buy button is disabled with no price and no "unavailable" text while loading; the "unavailable" text shows (and the button is disabled) when the product cannot be loaded and no price is known; the price is shown on the button when known; each `BillingMessage` maps to its string exactly once; when Pro is active the buy button is replaced by the active state and Restore remains reachable.

**Acceptance criteria.**
- Each state above has at least one assertion.
- No production behaviour or string changes.
- `./gradlew assembleDebug testDebugUnitTest lint` is green.

**Tests.** Robolectric + Compose tests in `app/src/test/.../ui/pro/ProScreenStatesTest.kt`, set up like `ProScreenAccessibilityTest`.

**Do not touch.** `PlayBillingGateway`, `BillingRepository` logic, Billing Library version, product IDs, `:core` prompt rules, strings, `versionCode`/`versionName`, `.github/workflows`, secrets. One PR, no stacking.

---

## 3. Guard against hard-coded UI strings (accessibility / localization)

**Problem.** Android lint's `HardcodedText` only checks XML layouts, not Compose. A hard-coded `Text("...")` or `contentDescription = "..."` is invisible to lint, is not translatable, and is not covered by the string-based accessibility tests. New apps will add screens quickly and drift.

**Exact behaviour.**
- Add a JVM unit test that scans `app/src/main/kotlin` and `core/src/main/kotlin` for string literals passed directly to `Text(`, `contentDescription =`, `label =`, `placeholder =`, `title =` and `Toast.makeText(`, and fails with `file:line` for each hit that is not a `stringResource`, `pluralStringResource` or `getString` call.
- Allow an explicit opt-out marker comment, `// non-ui-string`, on the same line, for the rare literal that is not user-visible.
- Fix any existing hit (move it to `strings.xml`) with no visible change; list them in the PR body.
- Mention the guard in `docs/NEW_APP.md`.

**Acceptance criteria.**
- The test passes on the template after any existing hits are moved to resources.
- Adding `Text("Hello")` to a screen makes it fail with the file and line.
- `./gradlew assembleDebug testDebugUnitTest lint` is green.

**Tests.** The scanner test, plus a small test that runs the scanning function on in-memory sample sources: a violation is reported, a `stringResource` use passes, and a marked line passes.

**Do not touch.** Visible copy (move strings as-is), billing, Room, backup, permissions, `versionCode`/`versionName`, `.github/workflows`, secrets. One PR, no stacking.

---

## 4. Themed (monochrome) adaptive icon and predictive back (store readiness)

**Problem.** The launcher icon is a single `drawable/ic_launcher.xml`. Play and Android 13+ expect an adaptive icon with a monochrome layer for themed icons, and the manifest does not opt in to predictive back (`enableOnBackInvokedCallback`). Both are quick wins that apps otherwise forget until a pre-launch report or review comment.

**Exact behaviour.**
- Replace the icon with an adaptive icon: `mipmap-anydpi-v26/ic_launcher.xml` (and `ic_launcher_round.xml`) using separate `foreground`, `background` and `monochrome` vector drawables. The design stays the same neutral placeholder; each app replaces the artwork.
- Point `android:icon` (and `android:roundIcon`) at the new resources.
- Add `android:enableOnBackInvokedCallback="true"` to `<application>`.
- Document in `docs/NEW_APP.md` ("Before you publish"): replace the three icon layers; keep the foreground inside the 66dp safe zone.

**Acceptance criteria.**
- The app installs and the icon renders on API 26+; the monochrome layer is present.
- Back from Settings and Pro returns to the previous screen as before.
- No permission or other manifest changes.
- `./gradlew assembleDebug testDebugUnitTest lint` is green with no new lint warnings.

**Tests.** A JVM test that parses the merged manifest/resources (as `ManifestPermissionsTest` does) and asserts the icon is adaptive with `foreground`, `background` and `monochrome`, and that `enableOnBackInvokedCallback` is `true`. `ManifestPermissionsTest` still passes unchanged.

**Do not touch.** Permissions (AD_ID and INTERNET stay), AD_ID settings (no `tools:node="remove"`), activity and intent-filter setup, `allowBackup` and `data_extraction_rules.xml`, `versionCode`/`versionName`, `.github/workflows`, secrets. One PR, no stacking.

---

## 5. In-app update: testable gateway and failure tests (crash-safety / test coverage)

**Problem.** `InAppUpdate` is constructed directly with an `Activity` and calls `AppUpdateManagerFactory`, so none of it is unit tested. It runs on every cold start from `MainActivity`; an unhandled failure in the update flow (no Play Store, a failed download, an install listener leak) must never affect the app, and every app made from the template inherits it.

**Exact behaviour.**
- Extract a small `UpdateGateway` interface (check for an available flexible update, start it, listener registration, complete) with the Play implementation behind it, as `BillingGateway` does for billing. `InAppUpdate` takes the gateway.
- Behaviour is unchanged on devices with Play. When the gateway is unavailable (`null` manager) or throws a non-cancellation exception, the failure goes to `onError` (the `Analytics.recordNonFatal` hook) and the app carries on.
- `release()` unregisters the listener exactly once, even if called twice.

**Acceptance criteria.**
- No update available: `readyToInstall` stays false, no error.
- Update downloaded: `readyToInstall` becomes true; `completeUpdate()` calls the gateway once.
- Gateway throws: one `onError`, no crash, `readyToInstall` stays false.
- `release()` twice unregisters once.
- `./gradlew assembleDebug testDebugUnitTest lint` is green.

**Tests.** Unit tests with a fake `UpdateGateway` for each case above, including cancellation being rethrown.

**Do not touch.** `BillingRepository`/`PlayBillingGateway`, Play review code, manifest and permissions, Room, backup, `versionCode`/`versionName`, `.github/workflows`, secrets. One PR, no stacking.

---

## 6. Hilt graph smoke test (test coverage)

**Problem.** The unit tests build ViewModels and repositories with hand-made fakes, so a broken Hilt module (missing `@Provides`, wrong scope, a `:core` binding that no longer resolves) is only found when the app crashes at launch. `TemplateApp` and `AppModule` are the wiring every new app inherits and change most when features are added.

**Exact behaviour.**
- Add `hilt-android-testing` and its KSP/kapt compiler (matching the existing Hilt setup, version catalog, `testImplementation`) and a Robolectric `@HiltAndroidTest` that launches `MainActivity`.
- Assert that injection succeeds and the Home screen is shown; fakes replace only Play Billing and the Firebase-backed `Analytics` (via `@TestInstallIn` replacing the modules that provide them) so nothing contacts Play services.
- Also resolve the singletons `ProTriggers`, `BillingRepository`, `BackupRepository` and `SettingsRepository` from the test component.
- No production code change except what is needed to make the modules replaceable.

**Acceptance criteria.**
- The test passes on the bare template without `google-services.json`.
- Removing a `@Provides` from `AppModule` makes it fail at injection.
- Existing tests are unchanged and still pass.
- `./gradlew assembleDebug testDebugUnitTest lint` is green.

**Tests.** The `@HiltAndroidTest` described above, in `app/src/test/.../HiltGraphTest.kt`.

**Do not touch.** Billing logic and Billing Library version, product IDs, Room schema and `app/schemas`, backup format, permissions, AD_ID settings, `versionCode`/`versionName`, `.github/workflows`, secrets. One PR, no stacking.
