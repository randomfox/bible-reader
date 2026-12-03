# Bible Reader

Bible Reader is an Android app for reading and comparing Bible translations. The [Claude Translation](https://github.com/randomfox/bible-translation) (CT) is built in. The King James Version, Berean Standard Bible, World English Bible, Young's Literal Translation, the Hebrew and Greek source texts (WLC and SBLGNT) and the Greek Textus Receptus can be downloaded in the app (⋮ → Download translations). Each comes straight from its publisher, eBible.org or the Hebrew and Greek projects on GitHub, and the app sets it up on the phone. It is built with Kotlin and Jetpack Compose. The release APK is about 3.5 MB.

> **Made with Claude.** The app and the Claude Translation were produced by Claude, Anthropic's AI model, working under the direction of the repository's owner. No human biblical scholars have reviewed the translation or its notes on the KJV. They will contain mistakes. Use them for reading and comparison, not as an authority, and check any passage that matters against established translations and the original texts.

**[Download the APK](https://github.com/randomfox/bible-reader/releases/latest)**

- **Reader:** a blue top bar with the reference and translation in the centre between previous and next chapter arrows, over a clean page with blue verse numbers and serif text. Swipe left or right to change chapter. It follows the phone's light or dark theme.
- **Quick Nav:** tap the reference or the list icon. Book names sit in three columns under swipeable Old and New Testament tabs, then a five-column grid of chapters. The translation button and Home are in its bar.
- **Compare translations** (the two-page button at the top left, or the ⋮ menu): tick any translations to show them under every verse of the one you're reading, lined up through the KJV keys. Where the numbering differs, the other reference is shown, for example `KJV 51:2` under Psalm 51:4. The bar lists every translation shown.
- **Switching translation** keeps the verse at the top of the screen, even where the two numberings differ.
- **Tap a verse** to open a panel with two tabs:
  - **Compare** shows the verse in every translation, the Hebrew or Greek included. Verses are matched through KJV numbering, so Malachi 3:19 in the Hebrew numbering lines up with KJV Malachi 4:1.
  - **Notes** shows every recorded difference from the KJV: its severity and category, both readings, the most likely meaning with its confidence, and the reasoning behind it. Below them come the differences from the BSB, set out the same way.
- **Dots after verses** mark recorded differences. A light dot is a nuance, amber a notable change, and red a major one. All 13 major differences are also contested passages, so in practice they show the ◆.
- **A green ○** after a verse marks a recorded difference from the Berean Standard Bible (since 0.9.0). The Claude Translation's repository records 422 of them in the 66 books, under the same rules as the KJV comparison. Each book's summary of them is in the book notes, beside the KJV ones.
- **A purple ◆** replaces the dot on a contested passage: one of the 65 readings that are still debated, such as Isaiah 7:14 or Psalm 22:16. Its note is labelled "Contested passage" and gives the confidence level, the reasoning and the other possible meanings. The diamond shows even where the translation now agrees with the KJV, as in Job 13:15.
- **Passages that span several verses** are marked on every verse, and tapping any of them shows the same note: Mark 16:9–20, John 7:53–8:11, Luke 22:43–44 and 1 John 5:7–8. The packs carry these spans in their own table, `note_spans`, which apps older than 0.5.0 ignore.
- **Your own notes:** in a verse's Notes tab, tap **+ Add note**. Notes use Markdown: `# headings`, `**bold**`, `*italic*`, `- lists`, `1. numbered lists`, `> quotes`, `` `code` ``, `~~strike~~`, and `---` rules. The editor has a toolbar for these and a **Preview** tab. A ✎ after a verse marks your note. Notes are tied to the KJV verse key, so a note shows under the same verse in every translation. **⋮ → My notes** lists them all, jumps to any one, and **Share all** exports them as one Markdown document. They're stored in their own database (`user.db`), separate from the translations, so updating or removing a translation never touches them, and Android's backup includes them.
- **The Apocrypha** (⋮ → Show the Apocrypha, off at first) adds the books the KJV of 1611 printed between the Testaments, and 3 and 4 Maccabees and Psalm 151 as in Orthodox Bibles. Quick Nav gets an Apocrypha tab, and reading runs from Malachi into 1 Esdras. Five of them belong inside other books in the Greek Bible, so they are shown there, under a green heading with a bar down the left:
  - the six additions to Esther (A before 1:1, B after 3:13, C after 4:17, D before 5:1, E after 8:12, F after 10:3);
  - the Prayer of Azariah and Song of the Three after Daniel 3:23;
  - Susanna and Bel as Daniel 13 and 14;
  - Psalm 151.
  - **Translations:** the KJV and WEB have them, read from eBible.org's USFM. The KJV prints the Rest of Esther, the Song of the Three, Susanna and Bel as books of their own, in the KJV's Latin-derived numbering (Esther 10:4–16:24). The WEB has whole Greek versions of Esther and Daniel, from which the app takes just the additions: the bracketed passages, 4:18–47, 5:1–2 and 10:4–14 in Esther, and 3:24–90, 13 and 14 in Daniel.
  - **Matching across translations:** verses are keyed to the KJV's references for these books. Where translations divide an addition into different numbers of verses, its verses are spread across the KJV's in order. Each translation keeps its own verse labels (`verse_labels`).
- **Red letters:** the words of Jesus print in red in the Claude Translation, the KJV and the WEB, in the reader, under compared verses and in a verse's Compare tab. **⋮ → Words of Jesus in red** turns it off. The KJV and WEB are marked as eBible.org publishes them. The Claude Translation's marking is made in its own repository: its quotation marks set where each speech starts and ends, and the WEB's marking says who is speaking. The BSB and YLT files have no such marking.
- **Explained words:** in the Claude Translation, words a first-time reader may not know (measures, money, feasts, offerings, peoples, places) have a dotted underline where they first come up in a chapter, or in a book for the common ones. Tap one to read a short note; **About → Explained words** lists them all, and **⋮ → Explain unfamiliar words** turns the underlines off. The notes come from the Claude Translation repository (`data/glossary.tsv`) and travel in its pack.
- **Verse markings** (⋮ → Verse markings, also linked from About and from every verse's Notes tab) explains each mark with a real verse: the dots, the ◆, ✎, missing verses, the Claude Translation's `[[ ]]` and `[ ]` brackets and capitalised pronouns, the KJV's italics, the Hebrew's ketiv and qere, and the references shown when compared verses are numbered differently, and red letters.
- **Listen** (⋮ → Listen) reads the chapter aloud from the verse at the top of the screen and carries on into the next chapter. The reader follows along. A player bar at the bottom has previous and next chapter, play and pause, speed (0.75× to 1.5×) and stop. The same controls appear in a notification and on the lock screen, and it keeps playing with the screen off. It pauses for calls and when headphones are unplugged.
  - **Recordings:** the BSB read by Bob Souer, from openbible.com, and the WEB read by Winfred Henson, from eBible.org. Both are public domain. Each chapter streams from its publisher as it plays, so a recording needs a connection. The recordings have no verse timings, so the reader doesn't highlight verses while one plays.
  - **The phone's voice:** Android's text-to-speech engine can read any English translation, the Claude Translation included, offline. It reads one verse at a time, so the reader highlights the verse being read and keeps it in view. Brackets and paragraph signs aren't read aloud. For the BSB and WEB, tap the reader's name in the player bar to switch between the recording and the phone's voice.
  - Android 13 and later asks once whether the app may show notifications, for the controls. Listening works either way.
- **Search:** full text search of the English translations. Use quotes for an exact phrase.
- **Other:** text size, notes on each book, and an About screen with each translation's licence and attribution.

Verses the KJV has but the critical text lacks, such as Matthew 17:21, appear in the Claude Translation as marked gaps that open their note.

## Opening a passage from another app

Other apps can open a passage with a link. Bible Year uses one to open each day's readings.

```
biblereader://BOOK/CHAPTER
biblereader://BOOK/CHAPTER/VERSE
biblereader://BOOK/CHAPTER/VERSE?translation=CODE
```

For example `biblereader://JOH/3`, `biblereader://JOH/3/16` or `biblereader://PSA/51/3?translation=CT`. BOOK can be the book's code (`JOH`), abbreviation (`John`), name (`1 John` or `1John`) or number from 1 to 66 (`43`), in any case. A chapter link opens the chapter at the top. A verse link scrolls to the verse and highlights it.

### Choosing the translation

Add `?translation=CODE` to open the passage in a particular translation. CODE is one of the codes on the Translations screen, in any case: `CT`, `KJV`, `BSB`, `WEB`, `YLT`, `HEB-GRK` or `TR`. **The chapter and verse are then read in that translation's own numbering**, and the app switches to it.

| Link | Opens |
|:--|:--|
| `biblereader://MAL/3/19?translation=CT` | Claude Translation, Malachi 3:19 |
| `biblereader://MAL/4?translation=KJV` | KJV, Malachi 4 |
| `biblereader://PSA/51/3?translation=CT` | Claude Translation, Psalm 51:3, which is KJV 51:1 |
| `biblereader://MAT/17/21?translation=KJV` | KJV, Matthew 17:21 |
| `biblereader://MAT/17/21?translation=CT` | Claude Translation, Matthew 17:22, the next verse it has |

The same rules apply within the translation as below: a verse it leaves out opens the next verse it has, and a chapter past the end of the book opens chapter 1.

**If the translation isn't downloaded**, the passage opens in the translation being read, and a prompt offers to download the one the link asked for. The reference is still read in the named translation's numbering, which the app knows for every translation it offers: Hebrew Bible and SBL Greek New Testament numbering for the Claude Translation and Hebrew & Greek, KJV numbering for the rest. So `biblereader://MAL/3/24?translation=HEB-GRK` opens KJV Malachi 4:6 for someone reading the KJV.

**An unknown code**, such as `?translation=NIV`, opens the passage in the translation being read, reading the reference as KJV, and says the translation isn't available.

The WEB uses KJV numbering except for the Romans doxology, which it prints at 14:24–26 where the KJV has 16:25–27.

### Without a translation, references are in KJV numbering

The chapter and verse in a link are always read as a KJV reference, and Bible Reader opens the same text in the translation you are reading. It finds it through the KJV key that every verse in every translation carries, the same way it lines up translations for comparison.

For the KJV, BSB, YLT and TR, a link opens exactly the reference it names. The WEB differs in only 3 verses. But the Claude Translation and the Hebrew & Greek texts follow the numbering of the Hebrew Bible and the SBL Greek New Testament, which differs from the KJV in about 2,000 verses. There, a link can open a different chapter or verse number from the one it names:

| Link | Opens in the Claude Translation | Why |
|:--|:--|:--|
| `biblereader://MAL/4` | Malachi 3:19 | The Hebrew Bible has no Malachi 4. KJV 4:1–6 is Hebrew 3:19–24. |
| `biblereader://JOE/2/28` | Joel 3:1 | KJV Joel 2:28–32 is Hebrew Joel 3, and KJV Joel 3 is Hebrew Joel 4. |
| `biblereader://DAN/4/1` | Daniel 3:31 | KJV Daniel 4:1–3 is Hebrew 3:31–33. |
| `biblereader://GEN/32` | Genesis 32, at verse 2 | KJV Genesis 31:55 is Hebrew 32:1, so KJV chapter 32 begins at Hebrew verse 2. |
| `biblereader://PSA/51` | Psalm 51, at the top | Hebrew verses 1–2 are the psalm's title and verse 3 is KJV verse 1. All three share KJV 51:1, and the link opens at the first. |
| `biblereader://PSA/51/2` | Psalm 51:4 | Two verses ahead, because of the title. |
| `biblereader://2CO/13/14` | 2 Corinthians 13:13 | KJV 13:14 is verse 13 in the SBL Greek New Testament. |
| `biblereader://REV/13/1` | Revelation 12:18 | KJV 13:1 starts at 12:18 in the SBL Greek New Testament. |
| `biblereader://MAT/17/21` | Matthew 17:22 | The SBL Greek New Testament has no 17:21, so the link opens the next verse it has. |

In detail:

- **A chapter link** opens at the top of the chapter that holds the KJV chapter's first verse. If that chapter starts partway through a chapter in this numbering, it scrolls to the verse where it starts and highlights it, as for Malachi 4.
- **A verse link** highlights the verse that holds the KJV verse. Where several verses share one KJV verse, as in a psalm's title, it is the first of them.
- **A KJV verse the translation leaves out** opens the next verse the translation has.
- **A reference past the end of the book in KJV numbering** opens the book at chapter 1. For example, `biblereader://JOE/4`: Joel 4 exists only in the Hebrew numbering.
- **Don't send a Hebrew- or Greek-numbered reference.** `biblereader://MAL/3/24` is read as KJV Malachi 3:24. KJV Malachi 3 has 18 verses, so the link opens the next KJV verse, 4:1, which is Malachi 3:19 in the Claude Translation, not 3:24.

Switching to another translation afterwards keeps the verse, as usual.

### Checking for Bible Reader from another app

On Android 11 and later, an app can only see whether Bible Reader is installed if it lists the package in its manifest:

```xml
<queries>
    <package android:name="io.github.randomfox.bible" />
</queries>
```

## Install

Download the APK from the [latest release](https://github.com/randomfox/bible-reader/releases/latest) on your phone, open it, and allow installs from your browser or file manager when Android asks. The APK is signed with a development key, not a store key.

**Updating (0.10.0 and later):** the app updates itself. When a newer version is released, the Translations screen shows it, and **⋮ → About this app → Check for updates** looks for one. Tap **Update**: the app downloads the APK from the release, checks its size and SHA-256 and that it is Bible Reader at the advertised version, and hands it to Android, which asks you to confirm. The first time, Android also asks you to allow Bible Reader to install apps. Android installs it only if it is signed with the same key as the installed app, and your translations and notes are kept. Versions before 0.10.0 have to be updated by hand once.

**What's new:** after the app or the Claude Translation is updated, the app shows once what changed, from the app's own changelog (`app/src/main/assets/changelog.md`) and the one the Claude Translation's pack carries (its `CHANGELOG.md`). **⋮ → About this app → What's new** lists every change. The other translations' publishers (eBible.org, and the Hebrew and Greek projects at pinned commits) don't publish changelogs, so there is none for them.

## Internet use and privacy

The app has the `INTERNET` permission and uses it only to download translations, to check for and download its own updates, and to stream recordings you choose to listen to:

- **When:** only on the Translations screen (⋮ → Download translations) and when you tap Check for updates. Opening it fetches one small file, `ct.json` from the Claude Translation's latest GitHub release, to see whether a newer Claude Translation is out, and `app.json` from this repository's latest release, to see whether a newer version of the app is out. **Check for updates** on the About screen fetches `app.json` too. Tapping **Download** or **Update** fetches that translation, or the app's APK from its GitHub release. The list of translations is part of the app. Listening to a recording streams each chapter while it plays. Nothing runs at startup, and nothing runs in the background except a recording you started.
- **Where:** straight from each translation's publisher. Nothing is rehosted.
  - **eBible.org** for the KJV, BSB, WEB, YLT and Textus Receptus: one zip each. That's `https://ebible.org/Scriptures/<module>_usfm.zip` for the KJV and WEB, whose USFM edition marks the words of Jesus, and `<module>_vpl.zip` for the rest.
  - **openbible.com** and **eBible.org** for recordings: one MP3 per chapter, streamed as it plays. The BSB read by Bob Souer is `https://openbible.com/audio/souer/BSB_<nn>_<Abc>_<nnn>.mp3`. For the WEB read by Winfred Henson, the app reads the book's folder listing at `https://ebible.org/eng-web/audio/` to find the chapter's file.
  - **raw.githubusercontent.com** for the Hebrew & Greek: the 39 books of the [Open Scriptures Hebrew Bible](https://github.com/openscriptures/morphhb) and the 27 books and the apparatus for Romans of the [SBL Greek New Testament](https://github.com/LogosBible/SBLGNT), at pinned commits.
- **What is sent:** ordinary HTTPS requests for those files. There is no account, analytics, advertising, crash reporting or tracking, and nothing you read, write in your notes or search leaves the phone. The publisher sees your IP address, as with any download.
- **Offline:** reading, comparing, notes, search and listening with the phone's voice need no connection. The Claude Translation is built in, and downloaded translations stay on the phone.

## How translations are stored and downloaded

- The app keeps one writable library database (`library.db`). Every translation's verses go into the same tables, with the layout described at the top of the Claude Translation repository's [`scripts/pack.py`](https://github.com/randomfox/bible-translation/blob/master/scripts/pack.py). A verse's id is `translation_id × 10,000,000 + n`, so translations never collide. Translation ids are fixed and saved in the app's settings, so never change or reuse one.
- **The Claude Translation** comes from its own repository's GitHub releases. There, `scripts/pack.py` builds it as a pack and `scripts/release.sh` publishes it as a release tagged `ct-<version>`, with `CT.db.gz` and `ct.json` (version, size, SHA-256 and download URL). The version is a hash of the pack's contents.
  - **In the APK:** the build bundles the [latest release](https://github.com/randomfox/bible-translation/releases/latest) as `assets/core.db`, with its version in `assets/core.version`. The app installs it on first run and when an APK update brings a new version.
  - **Without a new APK:** when the Translations screen opens, the app fetches `ct.json` from the latest release. If its version differs from the installed one, the CT row shows **Update** instead of "Built in". The download comes only from that repository's releases, is checked against its SHA-256 and is installed in place. The app keeps it until an APK update brings a newer bundled version. The CT can't be removed.
  - So to publish a change to the translation, commit and push it there and run its `scripts/release.sh`. Phones see **Update**, and the next Bible Reader build bundles it.
- **The other translations** are listed in `Sources.kt`, with where each comes from and how to read it. **Download** fetches the publisher's file, reads it on the phone (`SourceReader`), links each verse to its KJV references, and copies the rows in, building a search index for English texts.
  - eBible.org's texts use KJV numbering, so each verse's key is its own reference. The WEB's Romans doxology, at 14:24–26, is keyed to KJV 16:25–27.
  - The KJV and WEB are read from USFM (`Usfm` in `Sources.kt`) for their red-letter marking (`\wj`). The reader drops footnotes, headings and word-level attributes and puts the KJV's supplied words (`\add`) in brackets, so the verse text comes out as in eBible.org's verse-per-line files. For the KJV that's identical for all 31,102 verses. The Claude Translation repository's `scripts/usfm.py` is the same reader in Python, and the app's output was checked against it: same text, same 2,038 (KJV) and 2,077 (WEB) red ranges.
  - Red letters are stored in `red_letters` (verse id, start, end, as UTF-16 offsets into the verse text). The Claude Translation's come in its pack, and older apps ignore the table.
  - The Hebrew & Greek is read from the OSHB XML and the SBLGNT text files the same way the Claude Translation's source text was: morpheme slashes and variant signs removed, a ketiv marked `(K)` and followed by `[Q: qere]`, and Romans 16:25–27 added from the SBLGNT apparatus. It shares the Claude Translation's numbering, so it takes the Claude Translation's keys.
- Publishers can correct their files, so there is no checksum to compare. Instead the app checks that a download holds a whole text before installing it.
- Each entry has a recipe version. **Update** appears when the app carries a different one, for example after a pinned commit changes. **Remove** deletes the rows.

## Building

You need JDK 17 or later, the Android SDK (platform 36), Python 3 and curl. Before compiling, the build runs `scripts/fetch_ct.sh`, which checks the [latest Claude Translation release](https://github.com/randomfox/bible-translation/releases/latest) and, if it is newer than the copy in `app/src/main/assets/`, downloads its `CT.db.gz` (about 2 MB), checks its SHA-256 and unpacks it there. Offline, the build keeps the copy it has.

To try a translation change before releasing it, build its pack in a checkout of the Claude Translation repository and point the build at it:

```bash
(cd ../bible-translation && python3 -I scripts/pack.py)
CT_DIR=../bible-translation/dist ./gradlew :app:assembleDebug
```


To build the app:

```bash
echo "sdk.dir=/path/to/android-sdk" > local.properties
./gradlew :app:assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

`assembleRelease` makes a minified build of about 3.5 MB. It is signed with the debug key for now, so before publishing to a store, set up a real signing key.

Before a release, add its entry at the top of `app/src/main/assets/changelog.md`. `scripts/release.sh NOTES.md` publishes it: it builds the minified APK for the version in `app/build.gradle.kts` and creates the GitHub release `v<version>`, marked latest, with the APK and `app.json` (version, version code, size, SHA-256 and URL), which installed apps read to offer the update. To try updating without a release, build with `-PupdateBase=http://127.0.0.1:8765/`, serve `latest/download/app.json` and the APK from that address, and run `adb reverse tcp:8765 tcp:8765`.

## Adding a translation

The library holds any number of translations. Each keeps its own verse numbering, and each verse is tied to one or more KJV references (`verse_keys`). The Compare tab, translation switching, notes and links all work through those keys.

To add one, add a `CatalogEntry` to `CATALOG` in `Sources.kt`:

1. Give it a new `id`. Ids are saved in the app's settings, so never change or reuse one.
2. For an eBible.org text, set `source = Vpl("<module>")`, the module name in its `<module>_vpl.zip`, or `Usfm("<module>")` if its USFM edition marks the words of Jesus. If the text doesn't use KJV numbering, give a `remap` from its references to KJV ones. Any other format needs a reader in `SourceReader` and a `Source` type for it.
3. Set `markup`: `italic` if `[words]` mark supplied words, or `keep` if brackets are part of the text. Set `searchable`, `numbering`, and fill in `description`, `license` and `attribution`, which the Translations and About screens show.
4. Build and release the app.

Notes (`notes`) and book notes (`book_notes`) come only with the Claude Translation. They are keyed by KJV reference, so they show up under the same verse in every translation.

## Licence

The app and the scripts are dedicated to the public domain under [CC0 1.0](LICENSES/CC0-1.0.txt). The translations it bundles or downloads keep their own terms, given in [LICENSE.md](LICENSE.md) and on the app's About screen.
