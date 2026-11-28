#!/bin/bash
# Download bible.sqlite, which scripts/app_db.py builds the bundled Claude Translation pack from, into cache/sources/.
# It comes from the Claude Translation repository at a pinned commit; bump CT_COMMIT and CT_SHA256 to take a new
# version, then delete cache/sources/bible.sqlite. A file already there is kept, so a local copy can be used instead.
set -euo pipefail
cd "$(dirname "$0")/.."
CT_REPO=randomfox/bible-translation
CT_COMMIT=44fdb6f4b652521a33a6bb19e62a9b46d8fb6d62
CT_SHA256=4998dab49b5a16a7521d7ddaa892900df1f4d143ab7b8035eef19928a6e72df4
SRC=cache/sources
mkdir -p "$SRC"
if [ ! -f "$SRC/bible.sqlite" ]; then
  curl -fL --retry 3 -o "$SRC/bible.sqlite.part" "https://raw.githubusercontent.com/$CT_REPO/$CT_COMMIT/bible.sqlite"
  echo "$CT_SHA256  $SRC/bible.sqlite.part" | sha256sum -c --quiet
  mv "$SRC/bible.sqlite.part" "$SRC/bible.sqlite"
fi
