# Android app template

Shared starter for Postpole Apps small, offline Android apps.

## What's inside
- Kotlin, Jetpack Compose (Material 3, light/dark/dynamic colour, edge-to-edge)
- Single activity, Navigation Compose: Home (Room-backed list + add dialog), Settings, Pro (placeholders)
- Hilt, Room (schemas exported to `app/schemas`), DataStore Preferences
- minSdk 26, compileSdk/targetSdk 36, version catalog in `gradle/libs.versions.toml`
- Fully offline: no ads SDK, AD_ID / ADSERVICES permissions removed in the manifest
- Unit tests: Room DAO (Robolectric) and ViewModel

## Build
Requires JDK 21 and the Android SDK (`ANDROID_HOME` or `local.properties` with `sdk.dir`).

```
./gradlew assembleDebug testDebugUnitTest lint
./gradlew assembleRelease
```

## New app from this template
Change `applicationId`/`namespace` in `app/build.gradle.kts`, move the package, and set `app_name` in `strings.xml`.

## Analytics and crash reporting (required in every app)
Google Analytics for Firebase (GA4) and Crashlytics are wired through the `Analytics` interface. The template builds without Firebase (a no-op `Analytics` is used); each app adds its own `app/google-services.json` (git-ignored), and the google-services / crashlytics plugins are then applied automatically. Release builds upload the R8 mapping file and native symbols (`ndk.debugSymbolLevel = "FULL"`). Ad ID collection is intentionally left enabled for Google Ads conversion tracking. Set `privacy_policy_url` and `support_email` in `res/values/app_config.xml`.

Events: `app_open`, `first_launch`, `screen_view`, `pro_screen_view`, `purchase_started`, `purchase` (value + currency), `purchase_restored`, `backup_exported`, `backup_imported`.

## Backup
Settings > Back up to file / Restore from backup file use the Storage Access Framework (no storage permissions) and a versioned JSON format (`BackupRepository`); Items can also be exported as CSV. Android Auto Backup is off (`allowBackup=false` plus explicit `data_extraction_rules.xml`) so this is the only backup path.

## CI
The intended workflow is in `docs/ci.yml.example`; copy it to `.github/workflows/ci.yml`.
