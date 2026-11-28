#!/bin/bash
# Publish the Claude Translation pack (the same one the APK bundles) as CT.db.gz and ct.json in the GitHub release
# "claude-translation", so installed apps (0.5.0 and later) can update the built-in copy without a new APK.
# Re-running replaces the assets in place.
set -euo pipefail
cd "$(dirname "$0")/.."
REPO=randomfox/bible-reader
TAG=claude-translation
scripts/fetch_sources.sh
python3 -I scripts/app_db.py --publish
if ! gh release view "$TAG" --repo "$REPO" >/dev/null 2>&1; then
  gh release create "$TAG" --repo "$REPO" --title "Claude Translation pack" --latest=false \
    --notes "The Claude Translation pack that Bible Reader updates its built-in copy from. Built by scripts/app_db.py from the Claude Translation repository (https://github.com/randomfox/bible-translation). CC0 1.0; see LICENSE.md."
fi
gh release upload "$TAG" --repo "$REPO" --clobber dist/CT.db.gz dist/ct.json
echo "Published: https://github.com/$REPO/releases/tag/$TAG"
