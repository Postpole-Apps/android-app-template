# CLAUDE.md — Postpole Apps Android template

This repo is the shared starter for small, offline Android apps built by Postpole Apps. Every new app is created from it.

## Rules
- Work only on the issue you were given. One issue = one branch `issue-<number>` = one PR to `main`. Never push to `main`, never force-push, never merge.
- Kotlin + Jetpack Compose (Material 3), single-activity, Hilt, Room, DataStore, Coroutines/Flow. minSdk 26, compileSdk/targetSdk 36. Google Play Billing Library 8+ (prefer latest 9.x).
- Apps are fully offline: no backend, no accounts, no paid APIs, no ads SDK, no Advertising ID (remove AD_ID / ADSERVICES permissions via tools:node="remove").
- Firebase (Analytics + Crashlytics) must be optional: apply the google-services/crashlytics plugins only when `app/google-services.json` (or the flavor file) exists, so the project builds without it.
- Keep the build green: run `./gradlew assembleDebug testDebugUnitTest lint` before opening the PR and paste the result summary in the PR body.
- No secrets in code. Release signing reads from environment variables / local.properties only.
- Write clear PR descriptions: what changed, how to test, screenshots not required.
- If something in the issue is unclear or impossible, comment on the issue explaining why instead of guessing.
