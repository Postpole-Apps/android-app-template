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

## CI
The intended workflow is in `docs/ci.yml.example`; copy it to `.github/workflows/ci.yml`.
