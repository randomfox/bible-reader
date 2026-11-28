#!/bin/bash
# Put the latest Claude Translation release into the app: app/src/main/assets/core.db and core.version.
#
# The Claude Translation repository (https://github.com/randomfox/bible-translation) builds the pack and publishes it
# as a GitHub release (its scripts/release.sh). This fetches ct.json from the latest release and, if its version
# differs from the one already in the app, downloads CT.db.gz, checks its SHA-256 and unpacks it. The build runs it
# every time. Offline, it keeps the copy already there.
#
# To try an unreleased translation, build its pack in a checkout of that repository (python3 -I scripts/pack.py) and
# point CT_DIR at its dist folder:  CT_DIR=../bible-translation/dist ./gradlew :app:assembleDebug
set -euo pipefail
cd "$(dirname "$0")/.."
REPO=randomfox/bible-translation
ASSETS=app/src/main/assets
WORK=cache/ct
mkdir -p "$ASSETS" "$WORK"
field() { python3 -I -c 'import json,sys; print(json.load(open(sys.argv[1]))[sys.argv[2]])' "$1" "$2"; }

if [ -n "${CT_DIR:-}" ]; then
  cp "$CT_DIR/ct.json" "$WORK/ct.json"
  cp "$CT_DIR/CT.db.gz" "$WORK/CT.db.gz"
elif curl -fsSL --retry 2 -o "$WORK/ct.json.part" "https://github.com/$REPO/releases/latest/download/ct.json"; then
  mv "$WORK/ct.json.part" "$WORK/ct.json"
elif [ -f "$ASSETS/core.db" ]; then
  echo "warning: couldn't get the latest Claude Translation release (offline, or none published); keeping the one already in the app ($(cat "$ASSETS/core.version"))" >&2
  exit 0
else
  echo "error: couldn't download the latest Claude Translation release from github.com/$REPO" >&2
  exit 1
fi

VERSION=$(field "$WORK/ct.json" version)
if [ -f "$ASSETS/core.db" ] && [ "$(cat "$ASSETS/core.version" 2>/dev/null)" = "$VERSION" ]; then exit 0; fi
if [ "$(field "$WORK/ct.json" pack_format)" != 1 ]; then
  echo "error: the Claude Translation release needs a newer pack format than this app reads" >&2
  exit 1
fi
[ -n "${CT_DIR:-}" ] || curl -fsSL --retry 2 -o "$WORK/CT.db.gz" "$(field "$WORK/ct.json" url)"
echo "$(field "$WORK/ct.json" sha256)  $WORK/CT.db.gz" | sha256sum -c --quiet
gunzip -c "$WORK/CT.db.gz" > "$ASSETS/core.db.part"
mv "$ASSETS/core.db.part" "$ASSETS/core.db"
echo "$VERSION" > "$ASSETS/core.version"
echo "Bundled Claude Translation $VERSION"
