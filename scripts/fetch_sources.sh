#!/bin/bash
# Download the texts scripts/app_db.py builds the translation packs from, into cache/sources/.
#   bible.sqlite   the Claude Translation, its notes, the KJV and the Hebrew and Greek source texts, from the
#                  Claude Translation repository at a pinned commit (bump CT_COMMIT and CT_SHA256 to take a new one)
#   eBible.org     the BSB, WEB, YLT and Greek Textus Receptus as verse-per-line texts
# Files already present are kept. Building the app needs only bible.sqlite.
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
[ "${1:-}" = "--core" ] && exit 0

# eBible.org module name -> directory app_db.py reads it from
for pair in engbsb:engbsb eng-web:web engylt:engylt grctr:grctr; do
  mod=${pair%%:*} dir=$SRC/${pair##*:}
  [ -f "$dir/${mod}_vpl.txt" ] && continue
  mkdir -p "$dir"
  curl -fL --retry 3 -o "$dir/${mod}_vpl.zip" "https://ebible.org/Scriptures/${mod}_vpl.zip"
  unzip -oq "$dir/${mod}_vpl.zip" -d "$dir"
done
echo "Sources are in $SRC."
