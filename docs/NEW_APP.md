# Creating a new app from this template

1. **Create the repo.** On GitHub click **Use this template** on `Postpole-Apps/android-app-template`, then clone the new repo.
2. **Run the script** from the repo root:
   ```
   scripts/new-app.sh com.postpole.myapp "My App"
   ```
   It renames package/namespace/applicationId, moves the source dirs and Room schema dirs, sets `app_name`, and resets `versionCode 1` / `versionName 1.0.0`. From the app name with spaces removed (Dozelog stays Dozelog, Ghar Khata becomes GharKhata; punctuation that cannot appear in a Kotlin or Android style name is dropped from those type names only) it also renames the application class, the Android theme and the Compose theme, sets `rootProject.name` to the app name, and replaces the README title and intro plus the CLAUDE.md intro line with "<App Name> - Android app built by Postpole Apps" and a `TODO: app description.` placeholder. CLAUDE.md rules are kept; the rule that names the banned descriptor is rewritten on copy so the generated tree does not contain that word. Requires bash 4 or newer (on macOS: `brew install bash`, then run that bash). Add `--dry-run` (or `-n`) first to preview the moves and changed files without writing anything. A second run stops before writing because the template package is already gone. Works with GNU or BSD `sed`.
3. **Edit `app/src/main/res/values/app_config.xml`**: `privacy_policy_url` and `support_email`.
4. **Firebase (required: GA4 + Crashlytics).** Create a Firebase project, register the new applicationId, enable Analytics and Crashlytics, download `google-services.json` into `app/` (it is git-ignored). The Firebase plugins are applied automatically when it exists.
5. **Signing.** Create an upload keystore and add repo secrets `KEYSTORE_BASE64` (`base64 -w0 upload.jks`), `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD`. For local release builds put `KEYSTORE_FILE`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD` in `local.properties`. Never commit keys. The Release workflow fails if any signing secret is missing. Also add repo secret `GOOGLE_SERVICES_JSON` (the contents of `app/google-services.json`) so CI-built AABs include GA4 + Crashlytics; a Play upload fails without it.
6. **Play Console.** Create the app, fill the store listing, content rating, data safety (Ad ID is collected for Google Ads) and privacy policy. Create the one-time in-app product (default id `lifetime_full_access`, or set `-PproProductId`). Create a service account with release access and add its JSON as secret `PLAY_SERVICE_ACCOUNT_JSON`. The first AAB must be uploaded manually once.
7. **Workflows.** Copy `ci-templates/ci.yml` and `ci-templates/release.yml` to `.github/workflows/`. Bump `versionCode` before each Play upload. Pushes to `main` build a signed AAB artifact; run **Release** manually with `upload_to_internal_track` to upload a draft to the internal track.
8. **Verify:** `./gradlew assembleDebug testDebugUnitTest lint`.

## Before you publish

Tick every item before sending the app to Play review.

- [ ] **Replace the placeholders** in `app/src/main/res/values/app_config.xml` (`privacy_policy_url`, `support_email`). A placeholder privacy policy URL gets the listing rejected.
- [ ] **Run the store-readiness check:** `./gradlew testDebugUnitTest -PstoreReady=true`. `AppConfigTest` always checks that the URL is `https` with a host and the email has exactly one `@`. With `-PstoreReady=true` it also fails on any `example.com` value and names the value to fix. Without the flag the template stays green with its placeholders.
- [ ] **Data safety form** in Play Console matches what the app does:
  - GA4 (Firebase Analytics) and Crashlytics collect usage and crash data.
  - The Ad ID is collected (for Google Ads).
  - Data entered by the user stays on the device.
- [ ] The privacy policy at `privacy_policy_url` says the same as the data safety form.
- [ ] **Adding a locale?** Add a `<locale android:name="xx" />` entry to `app/src/main/res/xml/locales_config.xml` (it lists only `en` by default; Android 13+ shows only these languages in the per-app language setting), translate every string in `strings.xml` and every `core_*` string in a matching `values-xx/` folder, and mark the translation NEEDS NATIVE REVIEW until a native speaker has checked it. `LocaleConfigTest` fails if a listed locale has no `values-xx/strings.xml`.
- [ ] **Replace the three icon layers** in `app/src/main/res/drawable/`: `ic_launcher_background.xml`, `ic_launcher_foreground.xml` and `ic_launcher_monochrome.xml` (the themed-icon layer, a single colour). Keep the foreground inside the 66dp safe zone (the centre 66x66 of the 108x108 canvas) so launcher masks don't clip it.

## Screenshots

Debug builds can fill the Home screen with 8 sample items. Install the debug build on a fresh install, then launch it with the `seed_demo` extra:

```
adb shell am start -n <applicationId>/.MainActivity --ez seed_demo true
```

It does nothing if the items table already has rows, so repeating it never duplicates data (clear app data to re-seed). The seeder (`DebugSeeder`) lives in `src/debug` and is not part of release builds; release only has a no-op `DebugSeedHook` stub.

## Pro prompts, consent and review

The shared `:core` module (package `com.postpole.core`, not renamed by `scripts/new-app.sh`) holds the automatic Pro prompt policy, the sheet and card UI, UMP ads consent and the In-App Review rules. The app supplies triggers, thresholds, copy and product ids. The template wires one sample card trigger, `items_milestone`; see `app/.../prompt/TemplatePro.kt`, `di/AppModule.kt`, `HomeViewModel` and `HomeScreen`.

1. **Triggers.** Create an enum implementing `ProPromptTriggerDef` (`id` is the GA4 `trigger` value, `defaultSurface` is `SHEET` or `CARD`) with only the triggers Monetisation specified for the app. Don't add others.
2. **Thresholds.** Add the app's threshold keys to `ProPromptAppConfig.thresholds` (`ProPromptThreshold(rcKey, default, min, max)`; values are clamped in code) and to `res/xml/remote_config_defaults.xml` if the app has one. `RemoteProPromptConfig` only trusts values fetched from the server, so it never needs `setDefaultsAsync`.
3. **Rest points.** Declare each main screen as a `ProPromptRestPoint(id, hasCardSlot, hasSheetHost)`. Call `coordinator.markSaveCompleted()` first in every "saved" handler (then `proTriggers.qualify(trigger)` when the condition is met; never call `policy.qualify` directly) and `coordinator.onRestPoint(point)` when the main screen is entered or re-entered. The flag is valid only in the session that set it, so don't add your own lifecycle clearing.
4. **Entitlement.** Map billing to `ProAccess`: `PRO_OWNER` when the Pro product is owned, `REMOVE_ADS` when only `remove_ads` is owned, otherwise `FREE`. Emit `null` until the entitlement cache has loaded (`BillingRepository.access` does this). `REMOVE_ADS` owners get the card instead of a sheet; set `RemoveAdsPolicy.NONE` to switch them off entirely.
   **Adding a trigger:** (a) add an entry to the trigger enum (`TemplatePro.kt`) and its `ProPromptContent` in `contentFor`; (b) add its threshold, if any, to `ProPromptAppConfig.thresholds`; (c) at the point the condition is met call `proTriggers.qualify(MyTrigger.X)` from a coroutine (inject `ProTriggers`). It skips Pro owners, forwards to the policy, records a failure as a non-fatal instead of crashing, and rethrows cancellation. Add a ViewModel test for the condition and a `ProTriggersTest`-style check if you change its behaviour.
5. **Copy.** Supply a `ProPromptContent` per trigger in every locale the app ships (2-3 benefits, no countdowns, no "limited time" or "% off", no mention of ads, no prices in strings) and pass the Play `formattedPrice`. New locales are marked NEEDS NATIVE REVIEW. Add every `core_*` string to every locale too.
6. **Ads and paywalls.** Call `policy.onInterstitialShown()` from the interstitial code and `policy.onHardGateShown()` from every hard-gate paywall. If both a prompt and an interstitial are eligible, the prompt wins: skip the interstitial for the session.
7. **Consent.** Apps with ads implement `AdsInitializer` around the Mobile Ads SDK (called at most once, only after `canRequestAds()`) and pass it to `ConsentManager` in `AppModule`. Apps without ads keep the no-op. Never request an ad before consent allows it. To test: `./gradlew installDebug -PumpDebugEea=true` makes UMP act as if the device is in the EEA, so the form and Settings > Privacy options appear.
8. **Review.** List the app's value moments in an enum implementing `ReviewTriggerDef` and call `reviewPolicy.requestIfEligible(trigger)` at each one. The policy enforces once per moment, once per 90 days, never in session 1 and never in a session with a paywall view, an automatic prompt or an interstitial.
9. **Existing apps** (Wheelfile, Spoonfile) don't migrate with the template; a per-app issue switches them over.

## No hard-coded UI strings

Lint's `HardcodedText` only checks XML, so `HardcodedStringGuardTest` scans `app/src/main/kotlin` and `core/src/main/kotlin` for string literals passed directly to `Text(`, `contentDescription =`, `label =`, `placeholder =`, `title =` and `Toast.makeText(`. Each hit fails the test with `file:line`; move the text to `strings.xml` and use `stringResource`, `pluralStringResource` or `getString`. For the rare literal that is not user-visible, add `// non-ui-string` on the same line.

## Adding ads safely

The template ships no ads SDK. If your app adds one:

- Gate everything on `consentManager.adsGate.canRequestAds` (a `StateFlow<Boolean>` in `:core`). It is false by default and stays false if the consent callback fails or never arrives; it turns true only when UMP reports `canRequestAds()`.
- Initialize the ads SDK and load ads only when it is true (the `AdsInitializer` hook does this for you). Never call the SDK, or any ad or tracking call, before then.
- Keep the Settings "Privacy options" row reachable so users can change their choice; the gate follows consent if it is withdrawn.
- Do not remove the AD_ID permission or Ad ID collection.

## Changing the schema

Room migrations keep users' data across an app update. A version bump without one crashes on update, and `fallbackToDestructiveMigration` silently deletes the data. Never use it.

1. Bump `AppDatabase.VERSION` (the `@Database` version uses it).
2. Add a `Migration(N, N + 1)` to `AppDatabase.MIGRATIONS`, one per step, with SQL that preserves existing rows.
3. Build once and commit the new `app/schemas/<package>.AppDatabase/<version>.json`. Never edit or delete existing schema files.
4. Extend `MigrationTest` with a test that creates the old version, inserts rows, migrates and checks the data survived.

`SchemaGuardTest` fails if the current version has no exported schema JSON, or if a version above 1 has no registered migration from the previous version.

## Adding analytics events

Add new names to `AnalyticsEvents` / `AnalyticsParams` as `const val` strings. GA4 silently drops or truncates names that break its rules, so `AnalyticsNamesTest` fails (naming the constant) if a name is longer than 40 characters, doesn't match `^[A-Za-z][A-Za-z0-9_]*$`, starts with `firebase_`, `google_` or `ga_`, is duplicated within its object, or is a GA4 reserved event name such as `app_remove`, `session_start` or `user_engagement`. The standard events the template uses on purpose (`app_open`, `first_open`, `screen_view`, `purchase`) are on an explicit allow-list in the test.
