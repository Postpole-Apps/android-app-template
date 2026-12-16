# Next 6 template issues (batch b)

Six self-contained, ready-to-build issues drawn from the README, `CLAUDE.md` and the current code. One issue = one branch `issue-<number>` = one PR to `main`.

Scope notes:
- This is a follow-up to `docs/backlog/next-6.md`. All six specs there (Room migration harness, Pro screen state tests, hard-coded string guard, themed icon and predictive back, `UpdateGateway`, Hilt graph smoke test) are done and are not repeated. Other closed work (`ProTriggers`, `AdsGate`, SafeLaunch and Settings UI tests, `DebugSeeder`, `AppConfigTest`, backup restore safety, title cap) is not repeated either.
- Every issue shares these rules, repeated in each **Do not touch** section: no `versionCode`/`versionName` changes, no `.github/workflows` changes, no secrets or `google-services.json`, one PR from up-to-date `main` with `Closes #<issue>`, no stacking on other branches.
- Run Gradle only as `./gradlew <tasks>` from the repo root (no `cd`, no pipes, no absolute paths).
- The only data message in any copy is "your data is stored on your device". No connectivity claims.
- Every PR pastes the result summary of `./gradlew assembleDebug testDebugUnitTest lint` in its body.

---

## 1. Analytics naming guard: GA4 limits and reserved names (test coverage)

**Problem.** `AnalyticsEvents` and `AnalyticsParams` are hand-written strings that go straight to GA4. GA4 silently drops or truncates events that break its rules (event and parameter names up to 40 characters, letters, digits and underscores, starting with a letter, no reserved `firebase_`, `google_` or `ga_` prefix). Every app made from the template adds events here, and a bad name is only discovered in the dashboard weeks later, if at all.

**Exact behaviour.**
- Add a JVM unit test that reads every `const val` string in `AnalyticsEvents` and `AnalyticsParams` by reflection and fails with the offending name if it is longer than 40 characters, does not match `^[A-Za-z][A-Za-z0-9_]*$`, starts with `firebase_`, `google_` or `ga_`, or is a duplicate within its object.
- Also fail if a name is one of GA4's reserved event names that the app does not mean to use as standard (`app_open`, `first_open`, `screen_view`, `purchase` are fine because the template uses them as the standard events; the test keeps an explicit allow-list for these and fails for any other reserved name such as `app_remove`, `session_start`, `user_engagement`).
- Pure test: no production code change, no Firebase.
- Document the rules in one short paragraph in `docs/NEW_APP.md` ("Adding analytics events").

**Acceptance criteria.**
- The test passes on the bare template.
- Adding `const val X = "firebase_x"` or a 41-character name to `AnalyticsEvents` makes it fail and names the constant.
- `./gradlew assembleDebug testDebugUnitTest lint` is green.

**Tests.** `AnalyticsNamesTest` in `app/src/test/.../analytics/`, plus a small test of the validating function on in-memory sample names (valid, too long, bad characters, reserved prefix, duplicate).

**Do not touch.** `Analytics` behaviour, `FirebaseAnalyticsImpl`, existing event and parameter names or values, Crashlytics, AD_ID permission and Ad ID collection (never `tools:node="remove"`), Room schema, backup format, billing, `versionCode`/`versionName`, `.github/workflows`, secrets. One PR, no stacking.

---

## 2. Edit an item's title from Home (core feature, crash-safe)

**Problem.** Home can add and delete items (with Undo) but not fix a typo: the user has to delete and re-add, which changes the creation date and loses the item's position. Every app made from the template needs "edit" and each re-implements it, usually forgetting the title cap that keeps backups restorable.

**Exact behaviour.**
- Tapping an item row opens the same title dialog used for adding, prefilled with the current title (and the existing `current/max` counter). Confirm saves; Cancel leaves the item untouched.
- Add `HomeViewModel.renameItem(item, title)`: trim, truncate to `BackupRepository.MAX_TITLE_CHARS` exactly as `addItem` does, ignore a blank result and an unchanged title, update only `title` (id and `createdAt` unchanged), run through `launchSafely`.
- Add an `ItemDao` update query by id (`UPDATE items SET title = :title WHERE id = :id`). This is a query only: no entity or schema change.
- Renaming is not a positive action for the review policy and does not call `ProTriggers` or `policy.onSaved`.
- Strings in `strings.xml` only (for example the dialog title "Edit item"). Row semantics keep a TalkBack action label such as "Edit".

**Acceptance criteria.**
- Rename keeps `id` and `createdAt`; a blank, whitespace-only or unchanged title does nothing; a 600-character title is stored as 500.
- A failure sets `hasError` and records a non-fatal instead of crashing.
- The edit dialog draft survives rotation (`rememberSaveable`, like the add dialog).
- `./gradlew assembleDebug testDebugUnitTest lint` is green.

**Tests.** `HomeViewModelTest` cases for the rules above; `ItemDaoTest` for the update query; a Compose test that tapping a row shows the prefilled dialog and Confirm updates the list.

**Do not touch.** The `Item` entity, `AppDatabase` version and `app/schemas`, backup format and `MAX_TITLE_CHARS`, `ProTriggers` and `:core` prompt rules, billing, permissions, `versionCode`/`versionName`, `.github/workflows`, secrets. One PR, no stacking.

---

## 3. Build-rules guard: SDK levels, Billing version and Ad ID (compliance)

**Problem.** `CLAUDE.md` makes hard promises that only a reviewer enforces today: minSdk 26, compileSdk/targetSdk 36, Billing Library 8 or newer, AD_ID kept on, and GA4 and Crashlytics wired. A dependency bump, a copy-paste from another app or an overzealous "cleanup" could break one without any test failing, and Play rejects the upload only at release time (target SDK, Billing).

**Exact behaviour.**
- Add a JVM unit test that reads `gradle/libs.versions.toml` and `app/build.gradle.kts` (path found relative to the module project dir, like the existing tests find the manifest) and fails with a clear message if: `minSdk` is not 26; `compileSdk` or `targetSdk` is below 36; the `billing` version has a major below 8; the Firebase Analytics or Crashlytics libraries or plugins are missing from the build files.
- The existing `ManifestPermissionsTest` already covers AD_ID. Do not duplicate it; instead assert that no source under `app/src` contains `tools:node="remove"` next to `AD_ID` or `ADSERVICES`, only if that is not already covered there (read it first and skip this bullet if it is).
- The test only reads files and fails with the file and expected value. It never writes or edits build files.

**Acceptance criteria.**
- Passes on the bare template, which has no `google-services.json`.
- Changing `minSdk` to 24 or the billing version to `7.1.1` locally makes it fail with a message naming the setting.
- `./gradlew assembleDebug testDebugUnitTest lint` is green.

**Tests.** `BuildRulesTest` plus a small test of the parsing helpers on in-memory sample text (valid, bad minSdk, old billing, missing plugin).

**Do not touch.** The build files themselves (read only), the Billing Library version, `PlayBillingGateway`, product IDs, Room, backup, manifest and permissions, `versionCode`/`versionName`, `.github/workflows`, secrets. One PR, no stacking.

---

## 4. Per-app language picker support (localization readiness)

**Problem.** `docs/NEW_APP.md` expects apps to ship 2-3 locales, but the template does not declare which locales it supports. On Android 13+ the system's per-app language setting only lists languages the app declares in `locales_config.xml`; without it users cannot pick the app's language separately from the device language, and apps made from the template discover this at translation time.

**Exact behaviour.**
- Add `app/src/main/res/xml/locales_config.xml` listing only `en` (the one locale the template ships), and point `<application android:localeConfig="@xml/locales_config">` at it.
- Prefer the hand-written file. Only use `androidResources { generateLocaleConfig = true }` with `res/resources.properties` (`unqualifiedResLocale=en-US`) if the Android Gradle Plugin in the catalog supports it and it is simpler; pick one and note the choice in the PR body.
- Document in `docs/NEW_APP.md` ("Before you publish"): when adding a locale, add it to the locale config, translate every `strings.xml` and `core_*` string, mark it NEEDS NATIVE REVIEW.
- No UI is added; the system settings own the picker.

**Acceptance criteria.**
- The manifest declares `android:localeConfig` and the referenced file exists with `en`.
- No permission or other manifest changes beyond that attribute.
- `./gradlew assembleDebug testDebugUnitTest lint` is green with no new lint warnings.

**Tests.** A JVM test in the style of `AdaptiveIconTest` and `ManifestPermissionsTest` that asserts `localeConfig` is set, the XML file exists, lists at least `en`, and that every listed locale has a matching `values-<locale>/strings.xml` (except the default). `ManifestPermissionsTest` passes unchanged.

**Do not touch.** Permissions (AD_ID and INTERNET stay), AD_ID settings, activity and intent-filter setup, `allowBackup` and `data_extraction_rules.xml`, existing strings, Room, backup format, billing, `versionCode`/`versionName`, `.github/workflows`, secrets. One PR, no stacking.

---

## 5. Docs consistency test: referenced files and commands exist (documentation)

**Problem.** `README.md`, `CLAUDE.md` and `docs/NEW_APP.md` name many files, classes and Gradle commands (`ProTriggers`, `TemplatePro.kt`, `HardcodedStringGuardTest`, `-PstoreReady=true`, `ci-templates/ci.yml`, `scripts/new-app.sh`). Renames and moves are frequent, and stale docs mislead every new app's first hour.

**Exact behaviour.**
- Add a JVM unit test that reads `README.md`, `docs/NEW_APP.md` and `core/README` (if present) and extracts backticked tokens that look like repo paths (contain `/` and a file extension) or `*.kt` file names, then fails with `doc:line` and the token if no file of that path (or, for bare file names, no file with that name anywhere under the repo) exists.
- Skip tokens that are intentionally not in the repo: anything with `<` or `>` placeholders, `app/google-services.json`, `local.properties`, keystore and `upload.jks` names, URLs, and an explicit allow-list in the test with a comment saying why.
- Fix any stale reference the test finds (docs only), and list them in the PR body.
- The test is read-only, JVM only, and finds the repo root by walking up from the module directory.

**Acceptance criteria.**
- Passes after stale references are fixed.
- Renaming a referenced file, or typing `` `app/src/main/Nope.kt` `` into `docs/NEW_APP.md`, makes it fail with the doc, line and token.
- `./gradlew assembleDebug testDebugUnitTest lint` is green.

**Tests.** `DocsReferencesTest` plus a test of the extraction function on in-memory markdown (path found, placeholder skipped, URL skipped, allow-listed token skipped).

**Do not touch.** Any code behaviour, `CLAUDE.md` rules (read only), `docs/backlog/*` (specs may name files that do not exist yet), `scripts/new-app.sh` (note: `CoreIsolationTest` already dry-runs it and must still pass), Room, backup, billing, `versionCode`/`versionName`, `.github/workflows`, secrets. One PR, no stacking.

---

## 6. Backup and CSV export: app-named, testable default file names (usability)

**Problem.** `SettingsScreen` has a private `backupFileName(extension)` that returns `backup-<yyyy-MM-dd>.<ext>` for both the JSON backup and the CSV export. It is dated, but it has no app name (a Downloads folder full of `backup-...` files from several Postpole apps is ambiguous), the CSV is also called "backup", and the function is private, reads the current time directly and has no test.

**Exact behaviour.**
- Move `backupFileName` out of `SettingsScreen` into a small pure, testable function, for example `BackupFileNames.json(appName, now)` and `.csv(appName, now)`, returning `<app-name-slug>-backup-2026-12-16.json` and `<app-name-slug>-items-2026-12-16.csv`. The slug is lowercase, letters and digits only joined by `-`, with a fallback of `app` when the name has none; the date keeps using the device's local time zone, with the instant and zone passed in so tests are deterministic.
- `SettingsScreen` passes the result to the existing launchers. The app name comes from the `app_name` string resource, not a literal.
- No change to what is written: the JSON backup format, its version, CSV header and cell escaping stay exactly as they are.

**Acceptance criteria.**
- A name like "Ghar Khata" gives `ghar-khata-backup-2026-12-16.json`; punctuation-only names fall back to `app`.
- The existing Settings tests pass unchanged; the export and import flows still work with the system file picker (no storage permission added).
- `./gradlew assembleDebug testDebugUnitTest lint` is green.

**Tests.** Unit tests for the name function (slug, fallback, date at a fixed instant and zone, around midnight in a non-UTC zone), and a Settings test that the launcher receives the expected suggested name if the screen already exposes it for testing (otherwise cover the function only and say so).

**Do not touch.** `BackupRepository` and the backup format version, `InvalidBackupException` handling, the CSV formula-injection rules, the `Item` entity, Room schema, billing, permissions, `versionCode`/`versionName`, `.github/workflows`, secrets. One PR, no stacking.
