#!/bin/bash
# Publish the translation packs built by scripts/app_db.py as assets of the GitHub release "translations".
# The app downloads catalog.json and the packs from there. Re-running replaces the assets in place.
set -euo pipefail
cd "$(dirname "$0")/.."
REPO=randomfox/bible-reader
# Bible Reader 0.4.0 and earlier read catalog.json from the Claude Translation repository. They take the download
# address from the catalog's base_url, so only the catalog is copied there; the packs come from $REPO.
LEGACY_REPO=randomfox/bible-translation
TAG=translations
scripts/fetch_sources.sh
python3 -I scripts/app_db.py
if ! gh release view "$TAG" --repo "$REPO" >/dev/null 2>&1; then
  gh release create "$TAG" --repo "$REPO" --title "Translation packs" \
    --notes "Downloadable translations for Bible Reader. The app reads catalog.json from this release. Built by scripts/app_db.py; see LICENSE.md for each text's licence."
fi
gh release upload "$TAG" --repo "$REPO" --clobber dist/packs/catalog.json dist/packs/*.db.gz
gh release upload "$TAG" --repo "$LEGACY_REPO" --clobber dist/packs/catalog.json
echo "Published: https://github.com/$REPO/releases/tag/$TAG"
