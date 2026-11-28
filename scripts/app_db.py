"""Build the Claude Translation pack that Bible Reader bundles, from bible.sqlite.

Usage: python3 -I scripts/app_db.py

bible.sqlite comes from the Claude Translation repository (https://github.com/randomfox/bible-translation) and holds
the translation, its notes on the KJV and its book notes. scripts/fetch_sources.sh downloads it, at a pinned commit,
to cache/sources/bible.sqlite. The output is app/src/main/assets/core.db, with its content version in core.version.

With --publish it also writes dist/CT.db.gz and dist/ct.json (version, size, SHA-256, pack_format), which
scripts/publish_ct.sh uploads so installed apps can update the built-in copy without a new APK.

The other translations are not built here: the app downloads them from their publishers and reads them on the
phone (app/src/main/java/io/github/randomfox/bible/Sources.kt), into the same tables.

Pack tables (the app's library database has the same ones, plus an FTS4 table per searchable translation)
  meta          key/value: pack_format, translation id, version
  translations  one row: id, code, name, language, description, license, attribution, markup, searchable,
                sort, version.  markup: 'italic' = [words] are supplied words; 'keep' = brackets are text
  books         id 1..66, code, abbrev, name, testament, chapters (KJV count)
  verses        id, translation_id, book_id, chapter, verse, text.  id = translation_id * 10,000,000 + n
  verse_keys    verse_id, book_id, kjv_chapter, kjv_verse.  How the same verse is matched across translations
  notes         differences from the KJV, keyed by KJV reference
  book_notes    notes on a book
  note_spans    notes that cover a passage of several verses: the note sits at the first KJV verse and applies
                to every verse up to end_chapter:end_verse. A separate table, so apps older than 0.5.0, which
                copy only the tables above, still install the pack and simply ignore it.

The translation keeps its own (Hebrew Bible and SBL Greek New Testament) verse numbering; verse_keys tie every
verse to one or more KJV references.
"""
import gzip
import hashlib
import json
import pathlib
import shutil
import sqlite3
import sys
from dataclasses import dataclass, field

ROOT = pathlib.Path(__file__).resolve().parent.parent
SOURCES = ROOT / "cache/sources"
SRC = SOURCES / "bible.sqlite"
PACK_FORMAT = 1
VERSE_ID_BASE = 10_000_000

SCHEMA = """
CREATE TABLE meta (key TEXT PRIMARY KEY, value TEXT NOT NULL);
CREATE TABLE translations (
  id INTEGER PRIMARY KEY, code TEXT NOT NULL UNIQUE, name TEXT NOT NULL, language TEXT NOT NULL,
  description TEXT NOT NULL, license TEXT NOT NULL, attribution TEXT NOT NULL,
  markup TEXT NOT NULL, searchable INTEGER NOT NULL, sort INTEGER NOT NULL, version TEXT NOT NULL);
CREATE TABLE books (
  id INTEGER PRIMARY KEY, code TEXT NOT NULL, abbrev TEXT NOT NULL, name TEXT NOT NULL,
  testament TEXT NOT NULL, chapters INTEGER NOT NULL);
CREATE TABLE verses (
  id INTEGER PRIMARY KEY, translation_id INTEGER NOT NULL, book_id INTEGER NOT NULL,
  chapter INTEGER NOT NULL, verse INTEGER NOT NULL, text TEXT NOT NULL);
CREATE TABLE verse_keys (verse_id INTEGER NOT NULL, book_id INTEGER NOT NULL,
  kjv_chapter INTEGER NOT NULL, kjv_verse INTEGER NOT NULL);
CREATE TABLE notes (
  translation_id INTEGER NOT NULL, book_id INTEGER NOT NULL,
  kjv_chapter INTEGER NOT NULL, kjv_verse INTEGER NOT NULL, chapter INTEGER NOT NULL, verse INTEGER NOT NULL,
  severity INTEGER NOT NULL, category TEXT NOT NULL, kjv_reading TEXT NOT NULL,
  translation_reading TEXT NOT NULL, preferred TEXT NOT NULL, preferred_reading TEXT NOT NULL,
  confidence TEXT, context TEXT, note TEXT NOT NULL);
CREATE TABLE book_notes (translation_id INTEGER NOT NULL, book_id INTEGER NOT NULL,
  first_chapter INTEGER NOT NULL, last_chapter INTEGER NOT NULL, text TEXT NOT NULL);
CREATE TABLE note_spans (translation_id INTEGER NOT NULL, book_id INTEGER NOT NULL,
  kjv_chapter INTEGER NOT NULL, kjv_verse INTEGER NOT NULL, end_chapter INTEGER NOT NULL, end_verse INTEGER NOT NULL);
"""


@dataclass
class Translation:
    id: int            # stable: saved in the app's settings, so never change or reuse one
    code: str
    name: str
    language: str
    description: str
    license: str
    attribution: str
    markup: str
    searchable: bool
    # (book_id, chapter, verse, text, [(kjv_chapter, kjv_verse), ...])
    verses: list = field(default_factory=list)
    notes: list = field(default_factory=list)       # dict rows, keyed by KJV reference
    book_notes: list = field(default_factory=list)  # (book_id, first, last, markdown)
    spans: list = field(default_factory=list)       # (book_id, kjv_chapter, kjv_verse, end_chapter, end_verse)


def _keys(src, table_filter=""):
    keys = {}
    for b, c, v, kc, kv in src.execute("SELECT book_id, chapter, verse, kjv_chapter, kjv_verse FROM verse_map "
                                       "ORDER BY book_id, chapter, verse, kjv_chapter, kjv_verse"):
        keys.setdefault((b, c, v), []).append((kc, kv))
    return keys


def load_ft(src, meta):
    keys = _keys(src)
    t = Translation(
        id=1, code="CT", name="Claude Translation", language="en",
        description="Made by Claude, Anthropic's AI model, and not reviewed by human scholars, so check important "
                    "passages against other translations. A new translation from the Hebrew, Aramaic and Greek, made "
                    "with attention to the original "
                    "meaning and compared verse by verse with the KJV. [[ ]] marks passages judged to be later "
                    "additions; [ ] marks doubtful words.",
        license="CC0 1.0 (public domain dedication)",
        attribution=meta["attribution_nt"] + "\n\n" + meta["attribution_ot"],
        markup="keep", searchable=True)
    for b, c, v, kc, kv, text in src.execute("SELECT book_id, chapter, verse, kjv_chapter, kjv_verse, text FROM verses "
                                             "ORDER BY book_id, chapter, verse"):
        t.verses.append((b, c, v, text, keys.get((b, c, v)) or ([(kc, kv)] if kc else [])))
    cols = ["book_id", "kjv_chapter", "kjv_verse", "chapter", "verse", "severity", "category", "kjv_reading",
            "translation_reading", "preferred", "preferred_reading", "confidence", "context", "note"]
    for row in src.execute(f"SELECT {','.join(cols)} FROM differences ORDER BY book_id, chapter, verse, severity DESC"):
        d = dict(zip(cols, row))
        if d["kjv_chapter"] is None:
            d["kjv_chapter"], d["kjv_verse"] = d["chapter"], d["verse"]
        t.notes.append(d)
    t.book_notes = list(src.execute("SELECT book_id, first_chapter, last_chapter, markdown FROM book_notes "
                                    "ORDER BY book_id, first_chapter"))
    t.spans = list(src.execute("SELECT book_id, kjv_chapter, kjv_verse, end_kjv_chapter, end_kjv_verse FROM spans "
                               "ORDER BY book_id, kjv_chapter, kjv_verse"))
    return t


def write_pack(t, sort, books, out):
    """Writes one translation as a pack and returns its content version (a hash of everything in it)."""
    out.unlink(missing_ok=True)
    db = sqlite3.connect(out)
    db.executescript(SCHEMA)
    db.executemany("INSERT INTO books VALUES (?,?,?,?,?,?)", books)
    h = hashlib.sha256(repr((t.code, t.name, t.description, t.license, t.attribution, t.markup)).encode())
    for n, (b, c, v, text, keys) in enumerate(t.verses, 1):
        vid = t.id * VERSE_ID_BASE + n
        db.execute("INSERT INTO verses VALUES (?,?,?,?,?,?)", (vid, t.id, b, c, v, text))
        db.executemany("INSERT INTO verse_keys VALUES (?,?,?,?)", [(vid, b, kc, kv) for kc, kv in keys])
        h.update(repr((b, c, v, text, keys)).encode())
    cols = ["book_id", "kjv_chapter", "kjv_verse", "chapter", "verse", "severity", "category", "kjv_reading",
            "translation_reading", "preferred", "preferred_reading", "confidence", "context", "note"]
    for d in t.notes:
        db.execute(f"INSERT INTO notes (translation_id, {','.join(cols)}) VALUES (?{',?' * len(cols)})",
                   (t.id, *[d[k] for k in cols]))
        h.update(repr(sorted(d.items())).encode())
    db.executemany("INSERT INTO book_notes VALUES (?,?,?,?,?)", [(t.id, *bn) for bn in t.book_notes])
    h.update(repr(t.book_notes).encode())
    db.executemany("INSERT INTO note_spans VALUES (?,?,?,?,?,?)", [(t.id, *s) for s in t.spans])
    if t.spans:  # hashed only when present, so packs without spans keep their version
        h.update(repr(t.spans).encode())
    version = h.hexdigest()[:12]
    db.execute("INSERT INTO translations VALUES (?,?,?,?,?,?,?,?,?,?,?)",
               (t.id, t.code, t.name, t.language, t.description, t.license, t.attribution, t.markup,
                int(t.searchable), sort, version))
    db.executemany("INSERT INTO meta VALUES (?,?)", [("pack_format", str(PACK_FORMAT)), ("translation", str(t.id)),
                                                     ("version", version)])
    db.commit()
    db.execute("VACUUM")
    db.close()
    return version


def main():
    assets = ROOT / "app/src/main/assets"
    assets.mkdir(parents=True, exist_ok=True)
    if not SRC.exists():
        sys.exit(f"{SRC} is missing. Run scripts/fetch_sources.sh first.")
    src = sqlite3.connect(SRC)
    meta = dict(src.execute("SELECT key, value FROM meta"))
    books = []
    for bid, code, osis, name, test, ch in src.execute("SELECT id, code, osis, name, testament, chapters FROM books"):
        kjv_ch = src.execute("SELECT max(chapter) FROM kjv_verses WHERE book_id=?", (bid,)).fetchone()[0]
        books.append((bid, code, osis, name, test, kjv_ch))
    t = load_ft(src, meta)
    version = write_pack(t, 0, books, assets / "core.db")
    (assets / "core.version").write_text(version)
    print(f"{t.code:8} {len(t.verses):6} verses  version {version}")
    if "--publish" in sys.argv[1:]:
        dist = ROOT / "dist"
        dist.mkdir(exist_ok=True)
        gz = dist / "CT.db.gz"
        with open(assets / "core.db", "rb") as f, gzip.GzipFile(gz, "wb", mtime=0) as g:
            shutil.copyfileobj(f, g)
        data = gz.read_bytes()
        (dist / "ct.json").write_text(json.dumps({"version": version, "size": len(data), "pack_format": PACK_FORMAT,
                                                  "sha256": hashlib.sha256(data).hexdigest()}, indent=1) + "\n")
        print(f"         {gz} {len(data) / 1e6:.1f} MB")


if __name__ == "__main__":
    main()
