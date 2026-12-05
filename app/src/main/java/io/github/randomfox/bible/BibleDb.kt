package io.github.randomfox.bible

import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

data class Translation(
    val id: Int, val code: String, val name: String, val language: String, val description: String,
    val license: String, val attribution: String, val italicBrackets: Boolean, val searchable: Boolean,
    val version: String,
)

data class Book(val id: Int, val code: String, val abbrev: String, val name: String, val testament: String) {
    val nt get() = testament == "NT"
    /** The Quick Nav tab it is listed under: 0 Old Testament, 1 New Testament, 2 Apocrypha. */
    val tab get() = when (testament) { "NT" -> 1; "AP" -> 2; else -> 0 }
}

data class ChapterRef(val book: Int, val chapter: Int)

/** One row in a chapter. [id] is 0 for a verse the KJV has but this translation's source lacks. */
data class Verse(
    val id: Long, val book: Int, val chapter: Int, val verse: Int, val text: String,
    val noteCount: Int = 0, val maxSeverity: Int = 0, val hasUserNote: Boolean = false,
    /** A contested passage: one of its notes carries a context verdict with a confidence level. */
    val contested: Boolean = false,
    /** Where in [text] the words of Jesus are, for red letters. Empty where the translation doesn't mark them. */
    val red: List<IntRange> = emptyList(),
    /** How the translation numbers this verse, where it isn't plain chapter:verse (Greek additions). */
    val label: String? = null,
    /** The Apocrypha addition this verse belongs to, when shown inside another book; [opensInsert] on its first. */
    val insert: Apocrypha.Insert? = null,
    val opensInsert: Boolean = false,
    /** How many differences in meaning from the BSB are recorded for this verse (Claude Translation only). */
    val bsbCount: Int = 0,
    /** The words in [text] that the translation's glossary explains (Claude Translation only). */
    val words: List<Word> = emptyList(),
)

/** A word the glossary explains: where it stands in [Verse.text], and whether the reader underlines it there. */
data class Word(val range: IntRange, val id: Int, val shown: Boolean)

/** An explained word: its heading and the explanation. */
data class GlossaryEntry(val id: Int, val term: String, val note: String)

data class Note(
    val kjvChapter: Int, val kjvVerse: Int, val severity: Int, val category: String,
    val kjvReading: String, val translationReading: String, val preferred: String,
    val preferredReading: String, val confidence: String?, val context: String?, val note: String,
)

/** A difference in meaning between the Claude Translation and the Berean Standard Bible. */
data class BsbNote(val severity: Int, val category: String, val bsbReading: String, val translationReading: String,
                   val note: String)

data class Parallel(val translation: Translation, val verses: List<Verse>)

data class SearchHit(val translationId: Int, val verse: Verse)

/**
 * The app's library: one writable SQLite database holding every installed translation. Each translation
 * is installed from one of two places: the Claude Translation from a "pack" (bundled in the APK, or a newer release
 * of the Claude Translation repository, whose scripts/pack.py builds it), the rest from their publishers' own files, read on the phone (see Library.kt and Sources.kt).
 * Removing a translation deletes its rows.
 */
class BibleDb private constructor(private val db: SQLiteDatabase) {
    /** Installed translations, in display order. Compose state, so screens update after an install. */
    var translations by mutableStateOf(loadTranslations())
        private set

    private fun loadTranslations() = db.list(
        "SELECT id, code, name, language, description, license, attribution, markup, searchable, version " +
            "FROM translations ORDER BY sort"
    ) {
        Translation(it.getInt(0), it.getString(1), it.getString(2), it.getString(3), it.getString(4),
            it.getString(5), it.getString(6), it.getString(7) == "italic", it.getInt(8) == 1, it.getString(9))
    }

    fun isInstalled(id: Int) = translations.any { it.id == id }

    /** Copies a pack's rows into the library, replacing any older copy of the same translation. */
    fun install(pack: File) {
        db.execSQL("ATTACH DATABASE ? AS p", arrayOf(pack.path))
        try {
            val format = db.list("SELECT value FROM p.meta WHERE key='pack_format'") { it.getString(0) }.firstOrNull()
            require(format == PACK_FORMAT.toString()) { "This translation needs a newer version of the app." }
            val tid = db.list("SELECT id FROM p.translations") { it.getInt(0) }.single()
            db.beginTransaction()
            try {
                deleteRows(tid)
                db.execSQL("INSERT OR REPLACE INTO books SELECT * FROM p.books")
                for (t in listOf("translations", "verses", "verse_keys", "notes", "book_notes"))
                    db.execSQL("INSERT INTO $t SELECT * FROM p.$t")
                // Packs built before 0.5.0 have no note_spans table.
                if (db.list("SELECT 1 FROM p.sqlite_master WHERE type='table' AND name='note_spans'") { 1 }.isNotEmpty())
                    db.execSQL("INSERT INTO note_spans SELECT * FROM p.note_spans")
                // Packs built before 0.6.0 have no red_letters table, before 0.8.0 no verse_labels, and before
                // 0.9.0 no BSB comparison, before 0.10.0 no changelog, and before 0.11.0 no glossary.
                for (t in listOf("red_letters", "verse_labels", "bsb_notes", "bsb_book_notes", "changelog", "glossary",
                    "glossary_spans"))
                    if (db.list("SELECT 1 FROM p.sqlite_master WHERE type='table' AND name=?", t) { 1 }.isNotEmpty())
                        db.execSQL("INSERT INTO $t SELECT * FROM p.$t")
                if (db.list("SELECT searchable FROM p.translations") { it.getInt(0) }.single() == 1) {
                    db.execSQL("CREATE VIRTUAL TABLE fts_$tid USING fts4(content=\"\", text, tokenize=unicode61)")
                    db.execSQL("INSERT INTO fts_$tid (docid, text) SELECT id, text FROM verses WHERE translation_id=$tid")
                }
                db.setTransactionSuccessful()
            } finally {
                db.endTransaction()
            }
        } finally {
            db.execSQL("DETACH DATABASE p")
        }
        refresh()
    }

    /** Installs a translation read from its publisher's files, replacing any older copy of it. */
    fun install(e: CatalogEntry, verses: List<SourceVerse>) {
        db.beginTransaction()
        try {
            deleteRows(e.id)
            db.execSQL("INSERT INTO translations VALUES (?,?,?,?,?,?,?,?,?,?,?)", arrayOf<Any>(e.id, e.code, e.name,
                e.language, e.description, e.license, e.attribution, e.markup, if (e.searchable) 1 else 0, e.sort, e.version))
            val verse = db.compileStatement("INSERT INTO verses VALUES (?,?,?,?,?,?)")
            val key = db.compileStatement("INSERT INTO verse_keys VALUES (?,?,?,?)")
            val red = db.compileStatement("INSERT INTO red_letters VALUES (?,?,?)")
            val label = db.compileStatement("INSERT INTO verse_labels VALUES (?,?)")
            verses.forEachIndexed { n, v ->
                val id = e.id.toLong() * VERSE_ID_BASE + n + 1
                verse.bindLong(1, id); verse.bindLong(2, e.id.toLong()); verse.bindLong(3, v.book.toLong())
                verse.bindLong(4, v.chapter.toLong()); verse.bindLong(5, v.verse.toLong()); verse.bindString(6, v.text)
                verse.executeInsert()
                for ((kc, kv) in v.keys) {
                    key.bindLong(1, id); key.bindLong(2, v.book.toLong()); key.bindLong(3, kc.toLong()); key.bindLong(4, kv.toLong())
                    key.executeInsert()
                }
                for (r in v.red) {
                    red.bindLong(1, id); red.bindLong(2, r.first.toLong()); red.bindLong(3, r.last + 1L)
                    red.executeInsert()
                }
                v.label?.let { label.bindLong(1, id); label.bindString(2, it); label.executeInsert() }
            }
            if (e.searchable) {
                db.execSQL("CREATE VIRTUAL TABLE fts_${e.id} USING fts4(content=\"\", text, tokenize=unicode61)")
                db.execSQL("INSERT INTO fts_${e.id} (docid, text) SELECT id, text FROM verses WHERE translation_id=${e.id}")
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        refresh()
    }

    /** Every verse's KJV keys in a translation, by its own reference. */
    fun keysByReference(tid: Int): Map<Triple<Int, Int, Int>, List<Pair<Int, Int>>> {
        val out = HashMap<Triple<Int, Int, Int>, MutableList<Pair<Int, Int>>>(40_000)
        db.rawQuery("SELECT v.book_id, v.chapter, v.verse, k.kjv_chapter, k.kjv_verse FROM verses v " +
            "JOIN verse_keys k ON k.verse_id = v.id WHERE v.translation_id = ? ORDER BY v.id, k.kjv_chapter, k.kjv_verse",
            arrayOf(tid.toString())).use { c ->
            while (c.moveToNext())
                out.getOrPut(Triple(c.getInt(0), c.getInt(1), c.getInt(2))) { ArrayList(1) } += c.getInt(3) to c.getInt(4)
        }
        return out
    }

    fun remove(tid: Int) {
        db.beginTransaction()
        try { deleteRows(tid); db.setTransactionSuccessful() } finally { db.endTransaction() }
        refresh()
    }

    private fun deleteRows(tid: Int) {
        db.execSQL("DELETE FROM verse_keys WHERE verse_id IN (SELECT id FROM verses WHERE translation_id=$tid)")
        for (t in listOf("red_letters", "verse_labels", "glossary_spans"))
            db.execSQL("DELETE FROM $t WHERE verse_id BETWEEN ${tid * VERSE_ID_BASE} AND ${(tid + 1) * VERSE_ID_BASE - 1}")
        for (t in listOf("verses", "notes", "book_notes", "note_spans", "bsb_notes", "bsb_book_notes", "changelog", "glossary"))
            db.execSQL("DELETE FROM $t WHERE translation_id=$tid")
        db.execSQL("DELETE FROM translations WHERE id=$tid")
        db.execSQL("DROP TABLE IF EXISTS fts_$tid")
    }

    private fun refresh() {
        synchronized(chapterCache) { chapterCache.clear() }
        books = loadBooks()
        translations = loadTranslations()
    }
    var books: List<Book> = loadBooks()
        private set

    private fun loadBooks() = db.list("SELECT id, code, abbrev, name, testament FROM books ORDER BY id") {
        Book(it.getInt(0), it.getString(1), it.getString(2), it.getString(3), it.getString(4))
    }
    private val chapterCache = HashMap<Pair<Int, Boolean>, List<ChapterRef>>()

    /** The books a translation has. */
    fun bookIds(tid: Int): Set<Int> = db.list("SELECT DISTINCT book_id FROM verses WHERE translation_id=?", tid) { it.getInt(0) }.toSet()

    fun translation(id: Int) = translations.firstOrNull { it.id == id } ?: translations.first()
    fun installedVersion(id: Int) = translations.firstOrNull { it.id == id }?.version
    fun book(id: Int) = books[id - 1]

    /**
     * Every chapter of a translation, in reading order. Chapter counts differ between numberings. With [apocrypha],
     * its books come between the Testaments, except those shown inside other books, which add Daniel 13 and 14 and
     * Psalm 151 instead.
     */
    fun chapters(tid: Int, apocrypha: Boolean = false): List<ChapterRef> = synchronized(chapterCache) {
        chapterCache.getOrPut(tid to apocrypha) {
            val all = db.list("SELECT DISTINCT book_id, chapter FROM verses WHERE translation_id=?", tid) {
                ChapterRef(it.getInt(0), it.getInt(1))
            }
            val list = if (!apocrypha) all.filter { it.book <= 66 } else {
                val books = all.map { it.book }.toSet()
                all.filter { !Apocrypha.isInline(it.book) } + Apocrypha.INSERTS
                    .filter { it.book in books && (it.host to it.chapter) in Apocrypha.EXTRA_CHAPTERS }
                    .map { ChapterRef(it.host, it.chapter) }
            }
            list.sortedWith(compareBy({ Apocrypha.order(it.book) }, { it.chapter }))
        }
    }

    /** A chapter's verses; with [apocrypha], the additions the Greek Bible has in it, in their places. */
    fun chapter(tid: Int, book: Int, chapter: Int, apocrypha: Boolean = false): List<Verse> {
        val base = plainChapter(tid, book, chapter)
        if (!apocrypha) return base
        val blocks = Apocrypha.INSERTS.filter { it.host == book && it.chapter == chapter }
            .map { it to insertVerses(tid, it) }.filter { it.second.isNotEmpty() }
        if (blocks.isEmpty()) return base
        val out = ArrayList<Verse>(base.size + blocks.sumOf { it.second.size })
        fun place(after: Int) = blocks.filter { it.first.after == after }.forEach { out += it.second }
        place(0)
        for (v in base) { out += v; place(v.verse) }
        // An addition placed after a verse this translation doesn't have goes at the end.
        blocks.filter { b -> b.first.after != 0 && base.none { it.verse == b.first.after } }.forEach { out += it.second }
        return out
    }

    /** The verses of an addition in a translation, found by their KJV keys. */
    private fun insertVerses(tid: Int, ins: Apocrypha.Insert): List<Verse> {
        val sub = "FROM notes n WHERE n.rowid IN (${noteIds("v.id")})"
        return db.list(
            "SELECT v.id, v.book_id, v.chapter, v.verse, v.text, l.label, (SELECT count(*) $sub), " +
                "(SELECT max(n.severity) $sub), (SELECT count(n.confidence) $sub) FROM verses v " +
                "LEFT JOIN verse_labels l ON l.verse_id = v.id WHERE v.translation_id=? AND v.id IN (SELECT verse_id " +
                // Numbers in the SQL itself: bound arguments are text, which a computed value never equals.
                "FROM verse_keys WHERE book_id=${ins.book} AND kjv_chapter*1000+kjv_verse BETWEEN " +
                "${ins.from.first * 1000 + ins.from.second} AND ${ins.to.first * 1000 + ins.to.second}) ORDER BY v.id",
            tid
        ) { Verse(it.getLong(0), it.getInt(1), it.getInt(2), it.getInt(3), it.getString(4), it.getInt(6), it.getInt(7),
            contested = it.getInt(8) > 0, label = it.getStringOrNull(5), insert = ins) }
            .withRed().withWords().mapIndexed { i, v -> if (i == 0) v.copy(opensInsert = true) else v }
    }

    private fun plainChapter(tid: Int, book: Int, chapter: Int): List<Verse> {
        val sub = "FROM notes n WHERE n.rowid IN (${noteIds("v.id")})"
        val verses = db.list(
            "SELECT v.id, v.verse, v.text, (SELECT count(*) $sub), (SELECT max(n.severity) $sub), " +
                "(SELECT count(n.confidence) $sub), (${bsbCount("v")}) FROM verses v " +
                "WHERE v.translation_id=? AND v.book_id=? AND v.chapter=? ORDER BY v.verse", tid, book, chapter
        ) { Verse(it.getLong(0), book, chapter, it.getInt(1), it.getString(2), it.getInt(3), it.getInt(4),
            contested = it.getInt(5) > 0, bsbCount = it.getInt(6)) }.withRed().withWords()
        // Verses the KJV has and this translation's source text lacks (e.g. Matt 17:21), shown as gaps.
        val have = verses.map { it.verse }.toSet()
        val gaps = db.list(
            "SELECT verse, count(*), max(severity), count(confidence) FROM notes WHERE translation_id=? AND book_id=? " +
                "AND chapter=? AND translation_reading='(absent)' GROUP BY verse", tid, book, chapter
        ) { Verse(0, book, chapter, it.getInt(0), "", it.getInt(1), it.getInt(2), contested = it.getInt(3) > 0) }
            .filter { it.verse !in have && it.verse <= (have.maxOrNull() ?: 0) + 1 }
        return (verses + gaps).sortedBy { it.verse }
    }

    fun notes(verse: Verse, tid: Int): List<Note> {
        val cols = "n.kjv_chapter, n.kjv_verse, n.severity, n.category, n.kjv_reading, n.translation_reading, " +
            "n.preferred, n.preferred_reading, n.confidence, n.context, n.note"
        val map: (Cursor) -> Note = {
            Note(it.getInt(0), it.getInt(1), it.getInt(2), it.getString(3), it.getString(4), it.getString(5),
                it.getString(6), it.getString(7), it.getStringOrNull(8), it.getStringOrNull(9), it.getString(10))
        }
        return if (verse.id == 0L) db.list("SELECT $cols FROM notes n WHERE n.translation_id=? AND n.book_id=? " +
            "AND n.chapter=? AND n.verse=? ORDER BY n.severity DESC", tid, verse.book, verse.chapter, verse.verse, map = map)
        else db.list("SELECT DISTINCT $cols FROM notes n WHERE n.rowid IN (${noteIds(verse.id.toString())}) " +
            "ORDER BY n.severity DESC", map = map)
    }

    /** The differences from the BSB recorded for a verse of [tid] (only the Claude Translation has them). */
    fun bsbNotes(verse: Verse, tid: Int): List<BsbNote> = if (verse.id == 0L) emptyList() else db.list(
        "SELECT DISTINCT b.severity, b.category, b.bsb_reading, b.translation_reading, b.note FROM bsb_notes b " +
            "JOIN verse_keys k ON b.book_id=k.book_id AND b.kjv_chapter=k.kjv_chapter AND b.kjv_verse=k.kjv_verse " +
            "WHERE k.verse_id=? AND b.translation_id=? ORDER BY b.severity DESC", verse.id, tid
    ) { BsbNote(it.getInt(0), it.getString(1), it.getString(2), it.getString(3), it.getString(4)) }

    /** The same verse in every translation, matched through the shared KJV keys. */
    fun parallel(verse: Verse): List<Parallel> {
        val keys = if (verse.id == 0L) "SELECT ? AS b, ? AS c, ? AS v"
        else "SELECT book_id AS b, kjv_chapter AS c, kjv_verse AS v FROM verse_keys WHERE verse_id=?"
        val args: Array<Any> = if (verse.id == 0L) arrayOf(verse.book, verse.chapter, verse.verse) else arrayOf(verse.id)
        val rows = db.list(
            "SELECT DISTINCT v.translation_id, v.id, v.book_id, v.chapter, v.verse, v.text FROM ($keys) x " +
                "JOIN verse_keys k ON k.book_id=x.b AND k.kjv_chapter=x.c AND k.kjv_verse=x.v " +
                "JOIN verses v ON v.id=k.verse_id ORDER BY v.translation_id, v.chapter, v.verse", *args
        ) { it.getInt(0) to Verse(it.getLong(1), it.getInt(2), it.getInt(3), it.getInt(4), it.getString(5)) }
        val red = redLetters(rows.map { it.second.id })
        return translations.map { t ->
            Parallel(t, rows.filter { it.first == t.id }.map { (_, v) -> red[v.id]?.let { v.copy(red = it) } ?: v })
        }
    }

    /**
     * For every verse of a chapter, the matching verses in [others], matched through the KJV keys.
     * Keyed by verse id (or -verse for a gap row). Each matching verse is listed once, under the first
     * verse it matches, so a verse split differently in another numbering is not repeated.
     */
    fun parallelChapter(tid: Int, verses: List<Verse>, others: List<Int>): Map<Long, List<Pair<Translation, Verse>>> {
        val ids = verses.map { it.id }.filter { it > 0 }
        if (others.isEmpty() || ids.isEmpty()) return emptyMap()
        val v0 = verses.firstOrNull { it.insert == null } ?: verses.first()
        val order = ids.withIndex().associate { (i, id) -> id to i }
        val rows = db.list(
            "SELECT DISTINCT v1.id, v1.verse, v2.translation_id, v2.id, v2.book_id, v2.chapter, v2.verse, v2.text, l.label " +
                "FROM verses v1 JOIN verse_keys k1 ON k1.verse_id=v1.id JOIN verse_keys k2 ON k2.book_id=k1.book_id " +
                "AND k2.kjv_chapter=k1.kjv_chapter AND k2.kjv_verse=k1.kjv_verse JOIN verses v2 ON v2.id=k2.verse_id " +
                "AND v2.translation_id IN (${others.joinToString(",")}) LEFT JOIN verse_labels l ON l.verse_id=v2.id " +
                "WHERE v1.id IN (${ids.joinToString(",")}) ORDER BY v2.translation_id, v2.id"
        ) { Triple(it.getLong(0) to it.getInt(1), it.getInt(2), Verse(it.getLong(3), it.getInt(4), it.getInt(5), it.getInt(6),
            it.getString(7), label = it.getStringOrNull(8))) }
            .sortedBy { order[it.first.first] ?: 0 }
            .let { list -> val red = redLetters(list.map { it.third.id }); list.map { (p, t, v) -> Triple(p, t, red[v.id]?.let { v.copy(red = it) } ?: v) } }
        // A verse goes under the verse with the same reference if there is one (same numbering),
        // otherwise under the first verse it matches.
        val home = HashMap<Long, Long>()
        for ((p, _, v) in rows) {
            val (pid, pverse) = p
            // Additions are numbered differently in each translation, so they go under the first verse they match.
            if (v.id !in home || (v.book <= 66 && v.chapter == v0.chapter && v.verse == pverse)) home[v.id] = pid
        }
        val seen = HashSet<Long>()
        val out = LinkedHashMap<Long, MutableList<Pair<Translation, Verse>>>()
        for ((p, t, v) in rows) if (home[v.id] == p.first && seen.add(v.id))
            out.getOrPut(p.first) { mutableListOf() }.add(translation(t) to v)
        for (list in out.values) list.sortBy { (t, v) -> translations.indexOf(t) * 100000 + v.chapter * 1000 + v.verse }
        for (gap in verses.filter { it.id == 0L }) {
            val list = parallel(gap).filter { it.translation.id in others }
                .flatMap { p -> p.verses.filter { seen.add(it.id) }.map { p.translation to it } }
            if (list.isNotEmpty()) out[-gap.verse.toLong()] = list.toMutableList()
        }
        return out
    }

    /** The words of Jesus in these verses, by verse id. */
    private fun redLetters(ids: List<Long>): Map<Long, List<IntRange>> {
        val real = ids.filter { it > 0 }.distinct()
        if (real.isEmpty()) return emptyMap()
        return db.list("SELECT verse_id, start, \"end\" FROM red_letters WHERE verse_id IN (${real.joinToString(",")}) " +
            "ORDER BY verse_id, start") { it.getLong(0) to (it.getInt(1) until it.getInt(2)) }
            .groupBy({ it.first }, { it.second })
    }

    /** Adds the explained words to these verses. */
    private fun List<Verse>.withWords(): List<Verse> {
        val ids = map { it.id }.filter { it > 0 }
        if (ids.isEmpty()) return this
        val words = db.list("SELECT verse_id, start, \"end\", glossary_id, shown FROM glossary_spans " +
            "WHERE verse_id IN (${ids.joinToString(",")}) ORDER BY verse_id, start") {
            it.getLong(0) to Word(it.getInt(1) until it.getInt(2), it.getInt(3), it.getInt(4) == 1)
        }.groupBy({ it.first }, { it.second })
        return if (words.isEmpty()) this else map { v -> words[v.id]?.let { v.copy(words = it) } ?: v }
    }

    /** Every word a translation's glossary explains, in alphabetical order. */
    fun glossary(tid: Int): List<GlossaryEntry> =
        db.list("SELECT id, term, note FROM glossary WHERE translation_id=? ORDER BY term COLLATE NOCASE", tid) {
            GlossaryEntry(it.getInt(0), it.getString(1), it.getString(2))
        }

    fun glossaryEntry(tid: Int, id: Int): GlossaryEntry? =
        db.list("SELECT id, term, note FROM glossary WHERE translation_id=$tid AND id=$id") {
            GlossaryEntry(it.getInt(0), it.getString(1), it.getString(2))
        }.firstOrNull()

    private fun List<Verse>.withRed(): List<Verse> {
        val red = redLetters(map { it.id })
        return if (red.isEmpty()) this else map { v -> red[v.id]?.let { v.copy(red = it) } ?: v }
    }

    /** The KJV references a verse is tied to (for a gap row, its own reference). */
    fun keys(verse: Verse): List<Pair<Int, Int>> = if (verse.id == 0L) listOf(verse.chapter to verse.verse)
    else db.list("SELECT kjv_chapter, kjv_verse FROM verse_keys WHERE verse_id=? ORDER BY kjv_chapter, kjv_verse",
        verse.id) { it.getInt(0) to it.getInt(1) }

    /** KJV references for every verse of a chapter, by verse id. */
    fun chapterKeys(tid: Int, book: Int, chapter: Int): Map<Long, List<Pair<Int, Int>>> =
        db.list("SELECT v.id, k.kjv_chapter, k.kjv_verse FROM verses v JOIN verse_keys k ON k.verse_id=v.id " +
            "WHERE v.translation_id=? AND v.book_id=? AND v.chapter=?", tid, book, chapter) {
            it.getLong(0) to (it.getInt(1) to it.getInt(2))
        }.groupBy({ it.first }, { it.second })

    /** The first verse of a translation tied to a KJV reference. */
    fun findByKey(tid: Int, book: Int, kc: Int, kv: Int): Pair<Int, Int>? =
        db.list("SELECT v.chapter, v.verse FROM verse_keys k JOIN verses v ON v.id=k.verse_id WHERE k.book_id=? " +
            "AND k.kjv_chapter=? AND k.kjv_verse=? AND v.translation_id=? ORDER BY v.chapter, v.verse LIMIT 1",
            book, kc, kv, tid) { it.getInt(0) to it.getInt(1) }.firstOrNull()

    /** Where a chapter/verse in one translation falls in another translation's numbering. */
    fun mapPosition(fromTid: Int, book: Int, chapter: Int, verse: Int, toTid: Int): Pair<Int, Int>? {
        if (fromTid == toTid) return chapter to verse
        return db.list(
            "SELECT v2.chapter, v2.verse FROM verses v1 JOIN verse_keys k1 ON k1.verse_id=v1.id " +
                "JOIN verse_keys k2 ON k2.book_id=k1.book_id AND k2.kjv_chapter=k1.kjv_chapter " +
                "AND k2.kjv_verse=k1.kjv_verse JOIN verses v2 ON v2.id=k2.verse_id AND v2.translation_id=? " +
                "WHERE v1.translation_id=? AND v1.book_id=? AND v1.chapter=? AND v1.verse>=? " +
                "ORDER BY v1.verse, v2.chapter, v2.verse LIMIT 1", toTid, fromTid, book, chapter, verse
        ) { it.getInt(0) to it.getInt(1) }.firstOrNull()
    }

    /** Where a KJV reference is in a translation, or the first verse after it that the translation has. */
    fun fromKjv(tid: Int, book: Int, kjvChapter: Int, kjvVerse: Int): Pair<Int, Int>? = db.list(
        "SELECT v.chapter, v.verse FROM verse_keys k JOIN verses v ON v.id=k.verse_id AND v.translation_id=? " +
            "WHERE k.book_id=? AND (k.kjv_chapter>? OR (k.kjv_chapter=? AND k.kjv_verse>=?)) " +
            "ORDER BY k.kjv_chapter, k.kjv_verse, v.chapter, v.verse LIMIT 1", tid, book, kjvChapter, kjvChapter, kjvVerse
    ) { it.getInt(0) to it.getInt(1) }.firstOrNull()

    /**
     * A reference in a translation's own numbering: the verse itself, or the next one it has (a verse it leaves
     * out, or one past the chapter's end). Null if the chapter is past the end of the book.
     */
    fun position(tid: Int, book: Int, chapter: Int, verse: Int): Pair<Int, Int>? = db.list(
        "SELECT chapter, verse FROM verses WHERE translation_id=? AND book_id=? AND (chapter>? OR (chapter=? AND verse>=?)) " +
            "ORDER BY chapter, verse LIMIT 1", tid, book, chapter, chapter, verse
    ) { it.getInt(0) to it.getInt(1) }.firstOrNull()

    fun search(query: String, tid: Int, limit: Int = 500, apocrypha: Boolean = false): List<SearchHit> {
        val match = ftsQuery(query) ?: return emptyList()
        return db.list(
            "SELECT v.id, v.book_id, v.chapter, v.verse, v.text FROM fts_$tid f JOIN verses v ON v.id=f.docid " +
                "WHERE fts_$tid MATCH ? ${if (apocrypha) "" else "AND v.book_id <= 66"} ORDER BY v.id LIMIT ?", match, limit
        ) { SearchHit(tid, Verse(it.getLong(0), it.getInt(1), it.getInt(2), it.getInt(3), it.getString(4))) }
    }

    fun bookNotes(tid: Int, book: Int): List<String> =
        db.list("SELECT text FROM book_notes WHERE translation_id=? AND book_id=? ORDER BY first_chapter", tid, book) {
            it.getString(0)
        }

    /** A translation's changelog, newest first (only packs from 1 December 2026 on carry one). */
    fun changelog(tid: Int): List<ChangeEntry> =
        db.list("SELECT id, date, title, body FROM changelog WHERE translation_id=? ORDER BY id DESC", tid) {
            ChangeEntry(it.getInt(0).toString(), it.getString(1), it.getString(2), it.getString(3))
        }

    /** The installed version of the study notes, or null. Compose state, so screens update after a download. */
    var studyVersion by mutableStateOf<String?>(null)
        private set

    private fun loadStudyVersion() = db.list("SELECT version FROM study_info") { it.getString(0) }.firstOrNull()

    /** Replaces the study notes with these entries. */
    fun installStudy(entries: List<Study.Entry>, version: String) {
        db.beginTransaction()
        try {
            db.execSQL("DELETE FROM study"); db.execSQL("DELETE FROM study_info")
            val st = db.compileStatement("INSERT INTO study VALUES (?,?,?,?,?,?,?,?)")
            for (e in entries) for (r in e.refs) {
                st.bindLong(1, e.kind.ordinal.toLong()); st.bindString(2, e.title); st.bindLong(3, r.book.toLong())
                st.bindLong(4, r.c1.toLong()); st.bindLong(5, r.v1.toLong()); st.bindLong(6, r.c2.toLong())
                st.bindLong(7, r.v2.toLong()); st.bindString(8, e.body); st.executeInsert()
            }
            db.execSQL("INSERT INTO study_info VALUES (?)", arrayOf(version))
            db.setTransactionSuccessful()
        } finally { db.endTransaction() }
        studyVersion = loadStudyVersion()
    }

    fun removeStudy() {
        db.execSQL("DELETE FROM study"); db.execSQL("DELETE FROM study_info")
        studyVersion = null
    }

    /** A study note shown with a verse: the passage it is on, and its text. */
    data class StudyNote(val passage: Study.Passage, val body: String)

    /**
     * The study notes on passages that include this verse (through its KJV keys), the passage notes before the verse
     * notes: by where the passage starts, the longer first.
     */
    fun studyNotes(verse: Verse): List<StudyNote> {
        if (studyVersion == null || verse.book > 66) return emptyList()
        val keys = keys(verse).map { it.first * 1000 + it.second }
        if (keys.isEmpty()) return emptyList()
        val cond = keys.joinToString(" OR ") { "(c1*1000+v1 <= $it AND c2*1000+v2 >= $it)" }
        return db.list("SELECT DISTINCT c1, v1, c2, v2, body FROM study WHERE kind=${Study.Kind.NOTE.ordinal} " +
            "AND book_id=? AND ($cond) ORDER BY c1*1000+v1, c2*1000+v2 DESC", verse.book) {
            StudyNote(Study.Passage(verse.book, it.getInt(0), it.getInt(1), it.getInt(2), it.getInt(3)), it.getString(4))
        }
    }

    /** A book's introduction, summary, theme articles and profiles, in that order. */
    fun studyArticles(book: Int): List<Pair<Study.Kind, Pair<String, String>>> =
        if (studyVersion == null) emptyList()
        else db.list("SELECT kind, title, body FROM study WHERE book_id=? AND kind<>${Study.Kind.NOTE.ordinal} " +
            "GROUP BY kind, title ORDER BY kind, min(c1*1000+v1)", book) {
            Study.Kind.entries[it.getInt(0)] to (it.getString(1) to it.getString(2))
        }

    /** Set by [open] when it installed the Claude Translation bundled in the APK. */
    var ctFromApk = false
        private set

    fun bsbBookNotes(tid: Int, book: Int): List<String> =
        db.list("SELECT text FROM bsb_book_notes WHERE translation_id=? AND book_id=? ORDER BY first_chapter", tid, book) {
            it.getString(0)
        }

    companion object {
        private const val NAME = "library.db"
        private const val SCHEMA_VERSION = 2
        const val PACK_FORMAT = 1
        const val CORE_ID = 1
        /** A verse's id is translation_id × VERSE_ID_BASE + n, so translations never collide. */
        const val VERSE_ID_BASE = 10_000_000L

        private val SCHEMA = listOf(
            "CREATE TABLE translations (id INTEGER PRIMARY KEY, code TEXT NOT NULL UNIQUE, name TEXT NOT NULL, " +
                "language TEXT NOT NULL, description TEXT NOT NULL, license TEXT NOT NULL, attribution TEXT NOT NULL, " +
                "markup TEXT NOT NULL, searchable INTEGER NOT NULL, sort INTEGER NOT NULL, version TEXT NOT NULL)",
            "CREATE TABLE books (id INTEGER PRIMARY KEY, code TEXT NOT NULL, abbrev TEXT NOT NULL, name TEXT NOT NULL, " +
                "testament TEXT NOT NULL, chapters INTEGER NOT NULL)",
            "CREATE TABLE verses (id INTEGER PRIMARY KEY, translation_id INTEGER NOT NULL, book_id INTEGER NOT NULL, " +
                "chapter INTEGER NOT NULL, verse INTEGER NOT NULL, text TEXT NOT NULL)",
            "CREATE UNIQUE INDEX verses_ref ON verses (translation_id, book_id, chapter, verse)",
            "CREATE TABLE verse_keys (verse_id INTEGER NOT NULL, book_id INTEGER NOT NULL, " +
                "kjv_chapter INTEGER NOT NULL, kjv_verse INTEGER NOT NULL)",
            "CREATE INDEX verse_keys_verse ON verse_keys (verse_id)",
            "CREATE INDEX verse_keys_kjv ON verse_keys (book_id, kjv_chapter, kjv_verse)",
            "CREATE TABLE notes (translation_id INTEGER NOT NULL, book_id INTEGER NOT NULL, kjv_chapter INTEGER NOT NULL, " +
                "kjv_verse INTEGER NOT NULL, chapter INTEGER NOT NULL, verse INTEGER NOT NULL, severity INTEGER NOT NULL, " +
                "category TEXT NOT NULL, kjv_reading TEXT NOT NULL, translation_reading TEXT NOT NULL, " +
                "preferred TEXT NOT NULL, preferred_reading TEXT NOT NULL, confidence TEXT, context TEXT, note TEXT NOT NULL)",
            "CREATE INDEX notes_kjv ON notes (book_id, kjv_chapter, kjv_verse)",
            "CREATE TABLE book_notes (translation_id INTEGER NOT NULL, book_id INTEGER NOT NULL, " +
                "first_chapter INTEGER NOT NULL, last_chapter INTEGER NOT NULL, text TEXT NOT NULL)",
        )

        /**
         * Notes that cover a passage (e.g. Mark 16:9-20): the note sits at the first KJV verse and applies up to
         * end_chapter:end_verse. Added in 0.5.0 without a schema version bump, so existing libraries (and the
         * translations downloaded into them) are kept: open() creates the table, in new and old libraries alike.
         */
        private val SPANS_SCHEMA = listOf(
            "CREATE TABLE IF NOT EXISTS note_spans (translation_id INTEGER NOT NULL, book_id INTEGER NOT NULL, " +
                "kjv_chapter INTEGER NOT NULL, kjv_verse INTEGER NOT NULL, end_chapter INTEGER NOT NULL, end_verse INTEGER NOT NULL)",
            // The words of Jesus, as [start, end) offsets into verses.text. Added in 0.6.0 the same way.
            "CREATE TABLE IF NOT EXISTS red_letters (verse_id INTEGER NOT NULL, start INTEGER NOT NULL, \"end\" INTEGER NOT NULL)",
            "CREATE INDEX IF NOT EXISTS red_letters_verse ON red_letters (verse_id)",
            // How a verse is numbered where that isn't chapter:verse, e.g. the WEB's Greek additions. Added in 0.8.0.
            "CREATE TABLE IF NOT EXISTS verse_labels (verse_id INTEGER PRIMARY KEY, label TEXT NOT NULL)",
            // The Claude Translation's differences from the BSB, keyed by KJV reference like notes. Added in 0.9.0.
            "CREATE TABLE IF NOT EXISTS bsb_notes (translation_id INTEGER NOT NULL, book_id INTEGER NOT NULL, " +
                "kjv_chapter INTEGER NOT NULL, kjv_verse INTEGER NOT NULL, chapter INTEGER NOT NULL, verse INTEGER NOT NULL, " +
                "severity INTEGER NOT NULL, category TEXT NOT NULL, bsb_reading TEXT NOT NULL, " +
                "translation_reading TEXT NOT NULL, note TEXT NOT NULL)",
            "CREATE INDEX IF NOT EXISTS bsb_notes_kjv ON bsb_notes (book_id, kjv_chapter, kjv_verse)",
            "CREATE TABLE IF NOT EXISTS bsb_book_notes (translation_id INTEGER NOT NULL, book_id INTEGER NOT NULL, " +
                "first_chapter INTEGER NOT NULL, last_chapter INTEGER NOT NULL, text TEXT NOT NULL)",
            // What changed in each release of a translation (the Claude Translation's CHANGELOG.md). Added in 0.10.0.
            "CREATE TABLE IF NOT EXISTS changelog (translation_id INTEGER NOT NULL, id INTEGER NOT NULL, " +
                "date TEXT NOT NULL, title TEXT NOT NULL, body TEXT NOT NULL)",
            // Words a reader may not know, explained, and where they stand in the verses. Added in 0.11.0.
            "CREATE TABLE IF NOT EXISTS glossary (translation_id INTEGER NOT NULL, id INTEGER NOT NULL, " +
                "term TEXT NOT NULL, note TEXT NOT NULL)",
            "CREATE TABLE IF NOT EXISTS glossary_spans (verse_id INTEGER NOT NULL, start INTEGER NOT NULL, " +
                "\"end\" INTEGER NOT NULL, glossary_id INTEGER NOT NULL, shown INTEGER NOT NULL)",
            "CREATE INDEX IF NOT EXISTS glossary_spans_verse ON glossary_spans (verse_id)",
            // The Tyndale Open Study Notes, one row per passage an entry is on (KJV numbering). Added in 0.12.0.
            "CREATE TABLE IF NOT EXISTS study (kind INTEGER NOT NULL, title TEXT NOT NULL, book_id INTEGER NOT NULL, " +
                "c1 INTEGER NOT NULL, v1 INTEGER NOT NULL, c2 INTEGER NOT NULL, v2 INTEGER NOT NULL, body TEXT NOT NULL)",
            "CREATE INDEX IF NOT EXISTS study_book ON study (book_id, kind)",
            "CREATE TABLE IF NOT EXISTS study_info (version TEXT NOT NULL)",
        )

        /** An SQL expression counting the BSB differences recorded for the verse aliased [v] in its own translation. */
        fun bsbCount(v: String) =
            "SELECT count(*) FROM bsb_notes b JOIN verse_keys k ON b.book_id=k.book_id AND b.kjv_chapter=k.kjv_chapter " +
                "AND b.kjv_verse=k.kjv_verse WHERE k.verse_id=${v}.id AND b.translation_id=${v}.translation_id"

        /**
         * The notes that apply to a verse, as notes.rowid values: those keyed to one of its KJV references, and
         * those whose passage span covers one. [verse] is an SQL expression for the verse id.
         */
        fun noteIds(verse: String) =
            "SELECT n.rowid FROM notes n JOIN verse_keys k ON n.book_id=k.book_id AND n.kjv_chapter=k.kjv_chapter " +
                "AND n.kjv_verse=k.kjv_verse WHERE k.verse_id=$verse " +
            "UNION SELECT n.rowid FROM verse_keys k JOIN note_spans s ON s.book_id=k.book_id " +
                "AND k.kjv_chapter*1000+k.kjv_verse BETWEEN s.kjv_chapter*1000+s.kjv_verse AND s.end_chapter*1000+s.end_verse " +
                "JOIN notes n ON n.translation_id=s.translation_id AND n.book_id=s.book_id " +
                "AND n.kjv_chapter=s.kjv_chapter AND n.kjv_verse=s.kjv_verse WHERE k.verse_id=$verse"

        /**
         * Opens the library, creating it on first run (or after a schema change) and installing the
         * bundled Claude Translation when none is installed or when the APK brings a new version of it.
         * A newer CT downloaded from a Claude Translation release is kept until the next APK update.
         */
        suspend fun open(context: Context): BibleDb = withContext(Dispatchers.IO) {
            context.getDatabasePath("bible.db").let { if (it.exists()) context.deleteDatabase("bible.db") }  // 0.1 layout
            var sql = SQLiteDatabase.openOrCreateDatabase(context.getDatabasePath(NAME).also { it.parentFile?.mkdirs() }, null)
            if (sql.version != SCHEMA_VERSION) {
                sql.close()
                context.deleteDatabase(NAME)
                sql = SQLiteDatabase.openOrCreateDatabase(context.getDatabasePath(NAME), null)
                sql.beginTransaction()
                try {
                    SCHEMA.forEach(sql::execSQL)
                    sql.version = SCHEMA_VERSION
                    sql.setTransactionSuccessful()
                } finally { sql.endTransaction() }
            }
            SPANS_SCHEMA.forEach(sql::execSQL)
            // The Apocrypha's books, so a translation that has them can be read whichever pack the books table came from.
            for (b in Apocrypha.BOOKS) sql.execSQL("INSERT OR IGNORE INTO books VALUES (?,?,?,?,'AP',?)",
                arrayOf<Any>(b.id, b.code, b.abbrev, b.name, b.chapters))
            val lib = BibleDb(sql)
            lib.studyVersion = lib.loadStudyVersion()
            val bundled = context.assets.open("core.version").use { it.readBytes().decodeToString().trim() }
            // The bundled version this app last saw. If it hasn't changed, an installed CT that differs from
            // it was downloaded from a Claude Translation release (Translations → Update) and must not be replaced.
            val seenFile = File(context.filesDir, "core.bundled")
            val seen = runCatching { seenFile.readText().trim() }.getOrNull()
            val installed = lib.installedVersion(CORE_ID)
            if (installed == null || (installed != bundled && seen != bundled)) {
                val tmp = File(context.cacheDir, "core.db")
                context.assets.open("core.db").use { input -> tmp.outputStream().use { input.copyTo(it, 1 shl 16) } }
                try { lib.install(tmp) } finally { tmp.delete() }
                lib.ctFromApk = true
            }
            if (seen != bundled) runCatching { seenFile.writeText(bundled) }
            lib
        }

        /** Turns typed words into an FTS4 query: all words must appear, the last may be a prefix. */
        fun ftsQuery(text: String): String? {
            val phrase = text.trim().let { it.length > 2 && it.startsWith('"') && it.endsWith('"') }
            val words = Regex("[\\p{L}\\p{N}']+").findAll(text).map { it.value.replace("'", "") }
                .filter { it.isNotEmpty() }.toList()
            if (words.isEmpty()) return null
            return if (phrase) "\"" + words.joinToString(" ") + "\""
            else words.mapIndexed { i, w -> if (i == words.lastIndex) "$w*" else w }.joinToString(" ")
        }
    }
}

private fun Cursor.getStringOrNull(i: Int): String? = if (isNull(i)) null else getString(i)

private fun <T> SQLiteDatabase.list(sql: String, vararg args: Any, map: (Cursor) -> T): List<T> =
    rawQuery(sql, args.map { it.toString() }.toTypedArray()).use { c ->
        buildList { while (c.moveToNext()) add(map(c)) }
    }
