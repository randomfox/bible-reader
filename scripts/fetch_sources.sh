#!/bin/bash
# Download bible.sqlite, which scripts/app_db.py builds the bundled Claude Translation pack from, into cache/sources/.
# It comes from the Claude Translation repository at a pinned commit; bump CT_COMMIT and CT_SHA256 to take a new
# version, then delete cache/sources/bible.sqlite. A file already there is kept, so a local copy can be used instead.
set -euo pipefail
cd "$(dirname "$0")/.."
CT_REPO=randomfox/bible-translation
CT_COMMIT=1ceff90800aee6caafbf2302bb8301f59bb47251
CT_SHA256=80170389aef75e2cfd822cafeaafebcfc6b823250e7a5222148ed5a2e30e928a
SRC=cache/sources
mkdir -p "$SRC"
if [ ! -f "$SRC/bible.sqlite" ]; then
  curl -fL --retry 3 -o "$SRC/bible.sqlite.part" "https://raw.githubusercontent.com/$CT_REPO/$CT_COMMIT/bible.sqlite"
  echo "$CT_SHA256  $SRC/bible.sqlite.part" | sha256sum -c --quiet
  mv "$SRC/bible.sqlite.part" "$SRC/bible.sqlite"
fi
