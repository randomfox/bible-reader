package io.github.randomfox.bible

/**
 * The Apocrypha: the books the KJV of 1611 printed between the Testaments, plus 3 and 4 Maccabees and Psalm 151 as in
 * Orthodox Bibles. They are shown only when the reader turns them on (⋮ → Show the Apocrypha).
 *
 * Book ids 67-83 follow the 66, in the KJV's order. Verses are keyed in the KJV's numbering of these books, as the
 * 66 are: the Rest of Esther in its Latin chapters 10:4-16:24, the Song of the Three, Susanna and Bel as books of
 * their own.
 *
 * Five of them belong inside other books in the Greek Bible, so they are shown there, marked as additions, rather
 * than as books of their own: the six additions to Esther, the Prayer of Azariah and Song of the Three in Daniel 3,
 * Susanna and Bel as Daniel 13 and 14, and Psalm 151. [INSERTS] says where, by the KJV references of their verses,
 * so each translation's own numbering of them doesn't matter.
 */
object Apocrypha {
    data class ApBook(val id: Int, val code: String, val abbrev: String, val name: String, val chapters: Int)

    val BOOKS = listOf(
        ApBook(67, "1ES", "1Es", "1 Esdras", 9),
        ApBook(68, "2ES", "2Es", "2 Esdras", 16),
        ApBook(69, "TOB", "Tob", "Tobit", 14),
        ApBook(70, "JDT", "Jdt", "Judith", 16),
        ApBook(71, "ESG", "AddEsth", "Rest of Esther", 7),
        ApBook(72, "WIS", "Wis", "Wisdom of Solomon", 19),
        ApBook(73, "SIR", "Sir", "Sirach", 51),
        ApBook(74, "BAR", "Bar", "Baruch", 6),
        ApBook(75, "S3Y", "SgThree", "Song of the Three", 1),
        ApBook(76, "SUS", "Sus", "Susanna", 1),
        ApBook(77, "BEL", "Bel", "Bel and the Dragon", 1),
        ApBook(78, "MAN", "PrMan", "Prayer of Manasseh", 1),
        ApBook(79, "1MA", "1Mac", "1 Maccabees", 16),
        ApBook(80, "2MA", "2Mac", "2 Maccabees", 15),
        ApBook(81, "3MA", "3Mac", "3 Maccabees", 7),
        ApBook(82, "4MA", "4Mac", "4 Maccabees", 18),
        ApBook(83, "PS2", "Ps151", "Psalm 151", 1),
    )
    const val FIRST = 67
    const val ESG = 71; const val S3Y = 75; const val SUS = 76; const val BEL = 77; const val PS2 = 83
    private const val ESTHER = 17; private const val DANIEL = 27; private const val PSALMS = 19

    fun isApocrypha(book: Int) = book >= FIRST
    /** Books shown inside another book rather than on their own. */
    fun isInline(book: Int) = book == ESG || book == S3Y || book == SUS || book == BEL || book == PS2

    /**
     * Where an addition is shown: the verses whose KJV keys run from [from] to [to] in [book], placed in [host]
     * [chapter] after verse [after] (0: before verse 1, or a chapter of its own when the host has no such chapter).
     */
    data class Insert(val title: String, val book: Int, val from: Pair<Int, Int>, val to: Pair<Int, Int>,
                      val host: Int, val chapter: Int, val after: Int)

    val INSERTS = listOf(
        Insert("Addition A: Mordecai's dream", ESG, 11 to 2, 12 to 6, ESTHER, 1, 0),
        Insert("Addition B: the king's decree against the Jews", ESG, 13 to 1, 13 to 7, ESTHER, 3, 13),
        Insert("Addition C: the prayers of Mordecai and Esther", ESG, 13 to 8, 14 to 19, ESTHER, 4, 17),
        Insert("Addition D: Esther goes before the king", ESG, 15 to 1, 15 to 16, ESTHER, 5, 0),
        Insert("Addition E: the king's decree for the Jews", ESG, 16 to 1, 16 to 24, ESTHER, 8, 12),
        Insert("Addition F: Mordecai's dream explained", ESG, 10 to 4, 11 to 1, ESTHER, 10, 3),
        Insert("The Prayer of Azariah and the Song of the Three", S3Y, 1 to 1, 1 to 68, DANIEL, 3, 23),
        Insert("Susanna", SUS, 1 to 1, 1 to 64, DANIEL, 13, 0),
        Insert("Bel and the Dragon", BEL, 1 to 1, 1 to 42, DANIEL, 14, 0),
        Insert("Psalm 151", PS2, 1 to 1, 1 to 7, PSALMS, 151, 0),
    )

    /** Chapters that exist only to hold an addition: Daniel 13 and 14, Psalm 151. */
    val EXTRA_CHAPTERS = listOf(DANIEL to 13, DANIEL to 14, PSALMS to 151)

    /** Where to go for a verse of an inline book, in any translation's numbering of it: the host book and chapter. */
    fun host(book: Int, chapter: Int, verse: Int?): Pair<Int, Int> = when (book) {
        ESG -> ESTHER to when (chapter) {
            11, 12 -> if (chapter == 11 && verse == 1) 10 else 1
            13 -> if ((verse ?: 1) <= 7) 3 else 4
            14 -> 4
            15 -> 5
            16 -> 8
            else -> chapter  // translations that number the additions by their place in Esther (1, 3, 4, 5, 8, 10)
        }
        S3Y -> DANIEL to 3
        SUS -> DANIEL to 13
        BEL -> DANIEL to 14
        PS2 -> PSALMS to 151
        else -> book to chapter
    }

    /** Reading order: the Old Testament, the Apocrypha between the Testaments (as the KJV of 1611), the New. */
    fun order(book: Int) = when {
        book <= 39 -> book
        book >= FIRST -> book - FIRST + 40
        else -> book + BOOKS.size
    }

    /** USFM book code → id, for the books eBible.org's KJV and WEB have. */
    val USFM_IDS = BOOKS.associate { it.code to it.id }

    /**
     * The WEB prints Esther and Daniel twice: from the Hebrew, and in full from the Greek ("Esther (Greek)", "Daniel
     * (Greek)", which eBible.org codes ESG and DAG). Only the additions are taken from the Greek ones, keyed to the
     * KJV's verses of them: in Esther the bracketed passages (1:1, 3:13, 8:13), 4:18-47 and 10:4-14, and 5:1-2, where
     * the Greek retells the Hebrew 5:1-2 at length; in Daniel 3:24-90, 13 and 14. [verses] holds them under their
     * USFM codes as Greek-Esther and Greek-Daniel book ids [WEB_ESG] and [WEB_DAG].
     */
    fun arrangeWeb(verses: List<SourceVerse>): List<SourceVerse> {
        val out = ArrayList<SourceVerse>(verses.size)
        val esg = verses.filter { it.book == WEB_ESG }.associateBy { it.chapter to it.verse }
        val dag = verses.filter { it.book == WEB_DAG }
        for (v in verses) if (v.book != WEB_ESG && v.book != WEB_DAG) out += v
        fun bracketed(t: String) = Regex("""\[(.*?)]""", RegexOption.DOT_MATCHES_ALL).find(t)?.groupValues?.get(1)?.trim()
        fun unbracket(t: String) = t.replace("[", "").replace("]", "").trim()
        fun add(ins: Insert, parts: List<SourceVerse?>, text: (SourceVerse) -> String?) {
            val keys = kjvRange(ins)
            val got = parts.filterNotNull().mapNotNull { p -> text(p)?.takeIf { it.isNotBlank() }?.let { p to it } }
            got.forEachIndexed { i, (p, t) ->
                out += SourceVerse(ins.book, p.chapter, p.verse, t, spread(i, got.size, keys), label = "${p.chapter}:${p.verse}")
            }
        }
        val (a, b, c, d, e, f) = INSERTS
        add(a, listOf(esg[1 to 1])) { bracketed(it.text) }
        add(b, listOf(esg[3 to 13])) { bracketed(it.text) }
        add(c, (18..47).map { esg[4 to it] }) { unbracket(it.text) }
        add(d, listOf(esg[5 to 1], esg[5 to 2])) { it.text }
        add(e, listOf(esg[8 to 13])) { bracketed(it.text) }
        add(f, (4..14).map { esg[10 to it] }) { unbracket(it.text) }
        val song = INSERTS[6]; val sus = INSERTS[7]; val bel = INSERTS[8]
        val songVerses = dag.filter { it.chapter == 3 && it.verse in 24..90 }
        songVerses.forEachIndexed { i, v ->
            out += SourceVerse(S3Y, 1, v.verse - 23, v.text, spread(i, songVerses.size, kjvRange(song)), label = "3:${v.verse}")
        }
        for (v in dag) when (v.chapter) {
            13 -> out += SourceVerse(SUS, 1, v.verse, v.text, listOf(1 to v.verse), label = "13:${v.verse}")
            14 -> out += SourceVerse(BEL, 1, v.verse, v.text, listOf(1 to v.verse), label = "14:${v.verse}")
        }
        return out
    }
    /** Temporary ids for the WEB's Greek Esther and Greek Daniel while reading them. */
    const val WEB_ESG = 1043; const val WEB_DAG = 1066

    private operator fun <T> List<T>.component6() = this[5]

    /** The KJV references an insert covers, in order. The Rest of Esther's chapters 10-16 have these verses. */
    fun kjvRange(ins: Insert): List<Pair<Int, Int>> {
        val counts = if (ins.book == ESG) mapOf(10 to 13, 11 to 12, 12 to 6, 13 to 18, 14 to 19, 15 to 16, 16 to 24)
        else mapOf(1 to ins.to.second)
        return counts.flatMap { (c, n) -> (1..n).map { c to it } }
            .filter { (c, v) -> c * 1000 + v in ins.from.first * 1000 + ins.from.second..ins.to.first * 1000 + ins.to.second }
    }

    /** The share of [keys] for the [i]th of [n] verses that divide the same passage differently. */
    fun spread(i: Int, n: Int, keys: List<Pair<Int, Int>>): List<Pair<Int, Int>> {
        val a = i * keys.size / n
        val b = maxOf(a + 1, (i + 1) * keys.size / n)
        return keys.subList(a, minOf(b, keys.size))
    }
}
