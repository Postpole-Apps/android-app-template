#!/usr/bin/env bash
# Usage: scripts/new-app.sh <applicationId> "<App Name>"
# Renames the template package/namespace/applicationId, moves source dirs, sets app_name,
# resets versionCode/versionName and prints a setup checklist. Run from a fresh copy of the template.
set -euo pipefail

if [ $# -ne 2 ]; then
  echo "Usage: $0 <applicationId> \"<App Name>\"" >&2
  exit 1
fi

NEW_ID="$1"
APP_NAME="$2"
OLD_ID="com.postpole.template"

if ! [[ "$NEW_ID" =~ ^[a-z][a-z0-9_]*(\.[a-z][a-z0-9_]*)+$ ]]; then
  echo "Invalid applicationId '$NEW_ID' (expected e.g. com.postpole.myapp, lowercase)." >&2
  exit 1
fi
if [[ "$APP_NAME" == *[\&\<\>\"\\\|]* ]]; then
  echo "App name must not contain & < > \" \\ or |." >&2
  exit 1
fi

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$ROOT"

if [ "$NEW_ID" = "$OLD_ID" ]; then
  echo "applicationId is already $OLD_ID; nothing to rename." >&2
  exit 1
fi
if [ ! -d "app/src/main/kotlin/${OLD_ID//./\/}" ]; then
  echo "Template package $OLD_ID not found; was this script already run?" >&2
  exit 1
fi

OLD_PATH="${OLD_ID//./\/}"
NEW_PATH="${NEW_ID//./\/}"

# 1. Move source directories (main, test, androidTest if present).
for set in main test androidTest; do
  old_dir="app/src/$set/kotlin/$OLD_PATH"
  [ -d "$old_dir" ] || continue
  new_dir="app/src/$set/kotlin/$NEW_PATH"
  mkdir -p "$new_dir"
  cp -R "$old_dir"/. "$new_dir"/
  rm -rf "$old_dir"
  # Remove now-empty old parent dirs (up to the kotlin root).
  dir="$(dirname "$old_dir")"
  while [ "$dir" != "app/src/$set/kotlin" ] && rmdir "$dir" 2>/dev/null; do
    dir="$(dirname "$dir")"
  done
done

# 2. Replace the package id everywhere it appears (sources, gradle, manifest, Room schema dir name).
grep -rIl --exclude-dir=.git --exclude-dir=build --exclude-dir=.gradle --exclude-dir=scripts \
  --exclude-dir=ci-templates --exclude-dir=docs --exclude=README.md --exclude=CLAUDE.md \
  -F "$OLD_ID" . | while read -r f; do
  sed -i "s|$OLD_ID|$NEW_ID|g" "$f"
done

# Room schema folder is named after the database class' fully qualified name.
if [ -d "app/schemas/$OLD_ID.AppDatabase" ]; then
  mv "app/schemas/$OLD_ID.AppDatabase" "app/schemas/$NEW_ID.AppDatabase"
fi

# 3. App name.
sed -i "s|<string name=\"app_name\">.*</string>|<string name=\"app_name\">${APP_NAME}</string>|" \
  app/src/main/res/values/strings.xml

# 4. Reset version.
sed -i -E 's/^([[:space:]]*versionCode = ).*/\11/; s/^([[:space:]]*versionName = ).*/\1"1.0.0"/' \
  app/build.gradle.kts

cat <<EOF

Done: $OLD_ID -> $NEW_ID, app name "$APP_NAME", versionCode 1 / versionName 1.0.0.

Checklist (see docs/NEW_APP.md):
  [ ] Play Console: create the app and store listing (title, descriptions, screenshots, icon, feature graphic)
  [ ] Privacy policy URL: set privacy_policy_url (and support_email) in app/src/main/res/values/app_config.xml
  [ ] Pro product id: create the one-time in-app product in Play Console and match it
      (default 'lifetime_full_access', or pass -PproProductId=...)
  [ ] Firebase: create a project, register $NEW_ID, enable GA4 + Crashlytics,
      download google-services.json into app/ (git-ignored)
  [ ] Repo secrets: KEYSTORE_BASE64, KEYSTORE_PASSWORD, KEY_ALIAS, KEY_PASSWORD, PLAY_SERVICE_ACCOUNT_JSON
  [ ] Copy ci-templates/*.yml to .github/workflows/
  [ ] Replace the launcher icon and the Home/Item placeholders
  [ ] ./gradlew assembleDebug testDebugUnitTest lint
EOF
