#!/bin/bash
# Publish Bible Reader as a GitHub release.
#
#   scripts/release.sh NOTES.md
#
# Builds the minified release APK (assembleRelease) for the version in app/build.gradle.kts and publishes it as the
# release v<version>, marked latest, at the current commit, with NOTES.md as the release notes and its SHA-256
# appended. Beside the APK goes app.json (version, version code, size, SHA-256, download URL), which installed apps
# (0.10.0 and later) read from the latest release to offer the update: see Updater.kt.
#
# Commit and push everything first: the release is tagged at this commit.
set -euo pipefail
cd "$(dirname "$0")/.."
REPO=randomfox/bible-reader
NOTES=${1:?usage: scripts/release.sh NOTES.md}
if [ -n "$(git status --porcelain --untracked-files=no)" ]; then
  echo "Commit your changes first: the release is tagged at the current commit." >&2; exit 1
fi
git fetch -q origin
if [ "$(git rev-parse HEAD)" != "$(git rev-parse '@{u}')" ]; then
  echo "Push first: this branch and origin differ." >&2; exit 1
fi
NAME=$(sed -n 's/^ *versionName = "\(.*\)"/\1/p' app/build.gradle.kts)
CODE=$(sed -n 's/^ *versionCode = \([0-9]*\)/\1/p' app/build.gradle.kts)
TAG=v$NAME
if gh release view "$TAG" --repo "$REPO" >/dev/null 2>&1; then
  echo "Version $NAME is already released: https://github.com/$REPO/releases/tag/$TAG" >&2; exit 1
fi
GRADLE_USER_HOME=$PWD/cache/gradle ./gradlew -q :app:assembleRelease
OUT=cache/release/$NAME
mkdir -p "$OUT"
APK=$OUT/bible-reader-$NAME.apk
cp app/build/outputs/apk/release/app-release.apk "$APK"
SHA=$(sha256sum "$APK" | cut -d' ' -f1)
SIZE=$(stat -c %s "$APK")
cat > "$OUT/app.json" <<EOF
{
 "version": "$NAME",
 "version_code": $CODE,
 "size": $SIZE,
 "sha256": "$SHA",
 "url": "https://github.com/$REPO/releases/download/$TAG/bible-reader-$NAME.apk",
 "page": "https://github.com/$REPO/releases/tag/$TAG"
}
EOF
{ cat "$NOTES"; printf '\nSHA-256: `%s`\n' "$SHA"; } > "$OUT/notes.md"
gh release create "$TAG" --repo "$REPO" --target "$(git rev-parse HEAD)" --latest --title "Bible Reader $NAME" \
  --notes-file "$OUT/notes.md" "$APK" "$OUT/app.json"
echo "Released: https://github.com/$REPO/releases/tag/$TAG"
