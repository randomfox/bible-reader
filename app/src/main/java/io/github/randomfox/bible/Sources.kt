package io.github.randomfox.bible

import android.util.Xml
import org.xmlpull.v1.XmlPullParser
import java.io.InputStream
import java.text.Normalizer
import java.util.zip.ZipInputStream

/**
 * A translation the app can download. The app fetches it from the publisher's own files and builds its database
 * on the phone; nothing is rehosted. The list is part of the app, so adding a translation needs an app update.
 */
data class CatalogEntry(
    val id: Int, val code: String, val name: String, val language: String, val description: String,
    val license: String, val attribution: String, val markup: String, val searchable: Boolean, val sort: Int,
    /** "kjv" or "original" (Hebrew Bible / SBL Greek New Testament numbering), for links naming it. */
    val numbering: String,
    /**
     * The recipe's version. An installed copy with a different version shows Update. Bump it when the source
     * (a pinned commit) or the way the text is read changes.
     */
    val version: String,
    /** Approximate download size, for the Translations screen. */
    val sizeMb: Double,
    /** Host shown on the Translations screen. */
    val host: String,
    /** How to fetch and read it. */
    val source: Source?,
) {
    /** The Claude Translation: built into the APK, updatable from [CtPack], never removed. */
    val bundled get() = source == CtPack
}

sealed interface Source

/**
 * The Claude Translation's own pack, from the latest release of its repository (published there by
 * scripts/release.sh as ct-<version>), so the built-in copy can be updated without a new APK. ct.json gives the
 * pack's version, size, SHA-256 and the URL of that release's CT.db.gz.
 */
data object CtPack : Source {
    const val LATEST = "https://github.com/randomfox/bible-translation/releases/latest/download/ct.json"
    /** Packs are only downloaded from this repository's releases, whatever ct.json says. */
    const val RELEASES = "https://github.com/randomfox/bible-translation/releases/download/"
}

/** What ct.json says about the latest Claude Translation release. */
data class CtRelease(val version: String, val size: Long, val sha256: String, val format: Int, val url: String)

/**
 * An eBible.org verse-per-line text: a zip holding `<module>_vpl.txt`, one verse per line as `GEN 1:1 text`.
 * These use KJV numbering, so each verse's key is its own reference unless [remap] moves it.
 */
data class Vpl(val module: String, val remap: Map<Triple<Int, Int, Int>, Pair<Int, Int>> = emptyMap()) : Source {
    val url get() = "https://ebible.org/Scriptures/${module}_vpl.zip"
}

/**
 * An eBible.org USFM text: a zip of one .usfm file per book. Used instead of [Vpl] where the publisher marks the words
 * of Jesus (\wj), so the app can print them in red. The verse text comes out as in the VPL file (for the KJV, the same
 * verse for verse), with words the translators supplied in [brackets]. KJV numbering, as with [Vpl].
 */
data class Usfm(val module: String, val remap: Map<Triple<Int, Int, Int>, Pair<Int, Int>> = emptyMap(),
                /** USFM codes of the Apocrypha books to keep, with the book id each is read as. */
                val apocrypha: Map<String, Int> = emptyMap()) : Source {
    val url get() = "https://ebible.org/Scriptures/${module}_usfm.zip"
}

/**
 * The Hebrew and Greek texts the Claude Translation was made from: the Westminster Leningrad Codex from the
 * Open Scriptures Hebrew Bible and the SBL Greek New Testament, from their GitHub repositories at pinned commits.
 * They share the Claude Translation's numbering, so each verse takes the Claude Translation's keys.
 */
data object Original : Source {
    const val OSHB = "https://raw.githubusercontent.com/openscriptures/morphhb/db6c5c9b46b8f39346f10915ddb1a70dcd429901/wlc/"
    const val SBLGNT = "https://raw.githubusercontent.com/LogosBible/SBLGNT/d7f35adca9ec410e1d1499c63b4dd989d76c8d4d/data/"
    val OT = listOf("Gen", "Exod", "Lev", "Num", "Deut", "Josh", "Judg", "Ruth", "1Sam", "2Sam", "1Kgs", "2Kgs", "1Chr",
        "2Chr", "Ezra", "Neh", "Esth", "Job", "Ps", "Prov", "Eccl", "Song", "Isa", "Jer", "Lam", "Ezek", "Dan", "Hos",
        "Joel", "Amos", "Obad", "Jonah", "Mic", "Nah", "Hab", "Zeph", "Hag", "Zech", "Mal")
    val NT = listOf("Matt", "Mark", "Luke", "John", "Acts", "Rom", "1Cor", "2Cor", "Gal", "Eph", "Phil", "Col",
        "1Thess", "2Thess", "1Tim", "2Tim", "Titus", "Phlm", "Heb", "Jas", "1Pet", "2Pet", "1John", "2John", "3John",
        "Jude", "Rev")
    /** Files to fetch, in order; book ids follow from the position. */
    val files get() = OT.map { "$OSHB$it.xml" } + NT.map { "${SBLGNT}sblgnt/text/$it.txt" } + "${SBLGNT}sblgntapp/text/Rom.txt"
}

/**
 * One verse read from a source: its reference in the translation's own numbering, its text, its KJV keys and where in
 * the text the words of Jesus are, if the source marks them.
 */
class SourceVerse(val book: Int, val chapter: Int, val verse: Int, val text: String, val keys: List<Pair<Int, Int>>,
                  val red: List<IntRange> = emptyList(),
                  /** How the verse is numbered where that differs from chapter:verse (the WEB's Greek additions). */
                  val label: String? = null)

private const val EBIBLE = "Text from eBible.org (https://ebible.org/), which distributes it as public domain."

/** The translations the app offers, in display order. Ids are fixed: they are saved in the app's settings. */
val CATALOG = listOf(
    CatalogEntry(1, "CT", "Claude Translation", "en", "", "CC0 1.0 (public domain dedication)", "", "keep", true, 0,
        "original", "", 0.0, "github.com", CtPack),
    CatalogEntry(2, "KJV", "King James Version", "en",
        "The Authorized Version of 1611, in the standard 1769 text. Words in italics were supplied by the translators. " +
            "The words of Jesus are in red, as eBible.org marks them. Includes the Apocrypha the KJV of 1611 printed.",
        "Public domain (Crown patent in the UK)",
        "King James Version (1769 text) courtesy of the CrossWire Bible Society and eBible.org, https://ebible.org/. " +
            "Public domain outside the UK; in the UK printing is under Crown letters patent.",
        "italic", true, 1, "kjv", "usfm-2", 2.8, "ebible.org", Usfm("eng-kjv", apocrypha = Apocrypha.USFM_IDS)),
    CatalogEntry(4, "BSB", "Berean Standard Bible", "en",
        "A modern, readable translation from the Hebrew, Aramaic and Greek (2016, revised 2023). Verses the oldest " +
            "manuscripts lack are left out.",
        "Public domain",
        "Berean Standard Bible. Dedicated to the public domain by Bible Hub and the Berean Bible translation " +
            "committee (2023). $EBIBLE",
        "keep", true, 2, "kjv", "ebible-1", 4.3, "ebible.org", Vpl("engbsb")),
    CatalogEntry(5, "WEB", "World English Bible", "en",
        "A modern update of the American Standard Version of 1901, based on the Majority Text in the New Testament. " +
            "The words of Jesus are in red, as eBible.org marks them. Includes the Apocrypha (deuterocanonical books).",
        "Public domain",
        "World English Bible. Public domain; \"World English Bible\" is a trademark of eBible.org. $EBIBLE",
        // The WEB prints the Romans doxology at 14:24-26 (as the Majority Text does); the KJV has it at 16:25-27.
        "keep", true, 3, "kjv", "usfm-2", 3.2, "ebible.org",
        Usfm("eng-web", mapOf(Triple(45, 14, 24) to (16 to 25), Triple(45, 14, 25) to (16 to 26),
            Triple(45, 14, 26) to (16 to 27)),
            apocrypha = Apocrypha.USFM_IDS + mapOf("ESG" to Apocrypha.WEB_ESG, "DAG" to Apocrypha.WEB_DAG))),
    CatalogEntry(6, "YLT", "Young's Literal Translation", "en",
        "Robert Young's very literal translation (1862, revised 1898), which keeps the Hebrew and Greek tenses and " +
            "word order where it can. Words in italics were supplied by the translator.",
        "Public domain", "Young's Literal Translation (1898). Public domain. $EBIBLE",
        "italic", true, 4, "kjv", "ebible-1", 4.3, "ebible.org", Vpl("engylt")),
    CatalogEntry(3, "HEB-GRK", "Hebrew & Greek", "hbo,grc",
        "The texts the Claude Translation was made from: the Westminster Leningrad Codex for the Old Testament and " +
            "the SBL Greek New Testament for the New. (K) marks the written text (ketiv) and [Q: ] the reading " +
            "tradition (qere).",
        "Old Testament: public domain. New Testament: CC BY 4.0",
        "Greek New Testament: the SBL Greek New Testament, (c) 2010 Society of Biblical Literature and Logos Bible " +
            "Software, CC BY 4.0, https://creativecommons.org/licenses/by/4.0/ (source: " +
            "https://github.com/LogosBible/SBLGNT). Changes: variant signs removed; verse references linked to the " +
            "KJV; Romans 16:25-27 added from the SBLGNT apparatus, in the reading of WH, Tregelles and NA28. SBL and " +
            "Logos do not endorse this work.\n\nHebrew Old Testament: the Westminster Leningrad Codex, public domain, " +
            "from the Open Scriptures Hebrew Bible, https://github.com/openscriptures/morphhb. Changes: morpheme " +
            "divisions removed; ketiv and qere written inline.",
        "keep", false, 5, "original", "github-1", 7.0, "raw.githubusercontent.com", Original),
    CatalogEntry(7, "TR", "Textus Receptus", "grc",
        "The Greek \"Received Text\" of the New Testament, the kind of text the KJV was translated from. Compare it " +
            "with the SBL Greek New Testament (HEB-GRK) to see where the KJV's Greek differs.",
        "Public domain", "Greek Textus Receptus New Testament. Public domain due to its age. $EBIBLE",
        "keep", false, 6, "kjv", "ebible-1", 1.4, "ebible.org", Vpl("grctr")),
)

object SourceReader {
    private val VPL_LINE = Regex("""(\S+) (\d+):(\d+) ?(.*)""")

    /** Reads an eBible.org VPL zip. Books outside the 66 and empty verses are skipped. */
    fun vpl(zip: InputStream, src: Vpl, bookIds: Map<String, Int>): List<SourceVerse> {
        val out = ArrayList<SourceVerse>(32_000)
        ZipInputStream(zip).use { z ->
            while (true) {
                val e = z.nextEntry ?: break
                if (!e.name.endsWith("_vpl.txt")) continue
                z.bufferedReader().forEachLine { line ->
                    val m = VPL_LINE.matchEntire(line) ?: return@forEachLine
                    val b = bookIds[m.groupValues[1]] ?: return@forEachLine
                    val text = m.groupValues[4].trim()
                    if (text.isEmpty()) return@forEachLine
                    val c = m.groupValues[2].toInt(); val v = m.groupValues[3].toInt()
                    out += SourceVerse(b, c, v, text, listOf(src.remap[Triple(b, c, v)] ?: (c to v)))
                }
                break
            }
        }
        return out
    }

    /** Reads an eBible.org USFM zip. Books outside the 66 are skipped. [italic]: put supplied words (\add) in [brackets]. */
    fun usfm(zip: InputStream, src: Usfm, italic: Boolean): List<SourceVerse> {
        val out = ArrayList<SourceVerse>(32_000)
        ZipInputStream(zip).use { z ->
            while (true) {
                val e = z.nextEntry ?: break
                if (e.name.endsWith(".usfm", ignoreCase = true)) UsfmBook(src, italic, out).read(z.bufferedReader().readText())
            }
        }
        return out
    }

    private const val NS_OSIS = "http://www.bibletechnologies.net/2003/OSIS/namespace"

    /**
     * Reads one OSHB book. Each verse is flattened as the Claude Translation's source text was: words joined,
     * morpheme slashes removed, maqqef and punctuation glued on, a ketiv marked (K) and followed by [Q: qere].
     */
    fun oshb(input: InputStream, book: Int, keys: (Int, Int, Int) -> List<Pair<Int, Int>>): List<SourceVerse> {
        val out = ArrayList<SourceVerse>()
        val p = Xml.newPullParser().apply {
            setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, true)
            setInput(input, "UTF-8")
        }
        var ref: Pair<Int, Int>? = null
        val parts = ArrayList<Pair<String, String>>()  // (separator, text)
        while (p.next() != XmlPullParser.END_DOCUMENT) {
            if (ref != null && p.eventType == XmlPullParser.END_TAG && p.name == "verse") {
                val (c, v) = ref
                out += SourceVerse(book, c, v, join(parts), keys(book, c, v))
                ref = null; parts.clear()
                continue
            }
            if (p.eventType != XmlPullParser.START_TAG) continue
            if (ref == null) {
                if (p.name == "verse" && p.namespace == NS_OSIS) {
                    val id = p.getAttributeValue(null, "osisID").split('.')
                    ref = id[1].toInt() to id[2].toInt()
                }
                continue
            }
            // A direct child of the verse. Each branch reads through the child's end tag.
            when (if (p.namespace == NS_OSIS) p.name else "") {
                "w" -> {
                    val ketiv = p.getAttributeValue(null, "type") == "x-ketiv"
                    val t = text(p).replace("/", "")
                    parts += " " to if (ketiv) "$t(K)" else t
                }
                "seg" -> parts += "" to text(p)
                "note" -> qere(p)?.let { parts += " " to "[Q: $it]" }
                else -> skip(p)
            }
        }
        return out
    }

    private fun join(parts: List<Pair<String, String>>): String {
        val s = StringBuilder()
        for ((sep, t) in parts) {
            if (s.isNotEmpty() && !s.endsWith("־")) s.append(sep)
            s.append(t)
        }
        return s.toString().replace(Regex("\\s+"), " ").trim()
    }

    /** All text inside the current element; leaves the parser on its end tag. */
    private fun text(p: XmlPullParser): String {
        val sb = StringBuilder()
        var d = 1
        while (d > 0) when (p.next()) {
            XmlPullParser.START_TAG -> d++
            XmlPullParser.END_TAG -> d--
            XmlPullParser.TEXT -> sb.append(p.text)
        }
        return sb.toString()
    }

    private fun skip(p: XmlPullParser) {
        var d = 1
        while (d > 0) when (p.next()) {
            XmlPullParser.START_TAG -> d++
            XmlPullParser.END_TAG -> d--
        }
    }

    /** A note's qere reading (the words of its <rdg type="x-qere">, perhaps none), or null for any other note. */
    private fun qere(p: XmlPullParser): String? {
        var d = 1
        var inQere = 0
        var found = false
        val words = ArrayList<String>()
        while (d > 0) when (p.next()) {
            XmlPullParser.START_TAG -> {
                d++
                if (inQere > 0) inQere++
                else if (p.name == "rdg" && p.getAttributeValue(null, "type") == "x-qere") { inQere = 1; found = true }
                if (inQere > 0 && p.name == "w") { words += text(p).replace("/", ""); d--; inQere-- }
            }
            XmlPullParser.END_TAG -> { d--; if (inQere > 0) inQere-- }
        }
        return if (found) words.joinToString(" ") else null  // a qere with no words still shows, as [Q: ]
    }

    private val SBL_LINE = Regex(""".+? (\d+):(\d+)\t(.*)""")
    private val SIGLA = Regex("[⸀⸁⸂⸃⸄⸅]")

    /** Reads one SBLGNT book (`Rom 1:1<tab>text`), removing the variant signs. */
    fun sblgnt(input: InputStream, book: Int, keys: (Int, Int, Int) -> List<Pair<Int, Int>>): List<SourceVerse> =
        input.bufferedReader().readLines().mapNotNull { line ->
            val m = SBL_LINE.matchEntire(line.removePrefix("﻿")) ?: return@mapNotNull null
            val c = m.groupValues[1].toInt(); val v = m.groupValues[2].toInt()
            val text = SIGLA.replace(Normalizer.normalize(m.groupValues[3].trim(), Normalizer.Form.NFC), "")
            SourceVerse(book, c, v, text, keys(book, c, v))
        }

    /**
     * Romans 16:25-27, which the SBLGNT leaves out of its main text, from its apparatus: the reading of Westcott-Hort,
     * Tregelles and NA28 under the heading "Romans 16:24", tagged {WH Treg NA28} as in the Claude Translation's source.
     */
    fun romansDoxology(input: InputStream, keys: (Int, Int, Int) -> List<Pair<Int, Int>>): List<SourceVerse> {
        val eds = "WH Treg NA28"
        val lines = input.bufferedReader().readLines().map { it.removePrefix("﻿") }
        val i = lines.indexOf("Romans 16:24")
        if (i < 0) return emptyList()
        val out = ArrayList<SourceVerse>()
        for (line in lines.drop(i + 1)) {
            if (line.isBlank()) break
            val reading = line.substringAfter("]").trim()
            if (!reading.endsWith(" $eds")) continue
            val body = Normalizer.normalize(reading.dropLast(eds.length).trim(), Normalizer.Form.NFC)
            Regex("""(?:^| )(\d+) (.+?)(?= \d+ |$)""").findAll(body).forEach { m ->
                val v = m.groupValues[1].toInt()
                out += SourceVerse(45, 16, v, "{$eds} ${m.groupValues[2].trim()}", keys(45, 16, v))
            }
        }
        return out
    }
}

/**
 * One USFM book, read verse by verse. Footnotes and cross references are dropped, and so are headings, titles and
 * introductions, except a psalm's title, which joins verse 1 as in eBible.org's VPL files. Word-level markup (\w) keeps
 * the word and drops its attributes. \wj ... \wj* marks the words of Jesus. scripts/usfm.py in the Claude Translation
 * repository is the same reader in Python, checked against the VPL text.
 */
private class UsfmBook(val src: Usfm, val italic: Boolean, val out: MutableList<SourceVerse>) {
    private var book = 0; private var chapter = 0; private var verse = 0
    private val buf = StringBuilder()
    private val spans = ArrayList<IntArray>()  // [start, end) in buf
    private var wj = -1      // where an open \wj started in buf
    private var note = 0     // depth inside footnotes and cross references
    private var attr = false // inside \w ... \w*, where text after "|" is attributes

    fun read(text: String) {
        for (line in text.removePrefix("\uFEFF").lines()) {
            val m = LINE_MARKER.matchEntire(line)
            if (m != null) {
                val k = m.groupValues[1]
                if (k == "id") {
                    flush(); buf.setLength(0); spans.clear(); wj = -1; verse = 0; chapter = 0
                    val code = m.groupValues[2].trim().substringBefore(' ')
                    book = (BOOKS.indexOf(code) + 1).takeIf { it > 0 } ?: src.apocrypha[code] ?: 0  // 0: skipped
                    continue
                }
                if (k == "c") {
                    flush(); buf.setLength(0); spans.clear(); verse = 0
                    chapter = m.groupValues[2].trim().substringBefore(' ').toIntOrNull() ?: chapter
                    continue
                }
                if (k in DROP) continue
            }
            buf.append(' ')
            var pos = 0
            for (vm in VERSE.findAll(line)) {
                tokens(line.substring(pos, vm.range.first))
                flush()
                verse = vm.groupValues[1].toInt()
                pos = vm.range.last + 1
            }
            tokens(line.substring(pos))
        }
        flush()
    }

    private fun tokens(seg: String) {
        for (t in TOKEN.findAll(seg)) {
            val txt = t.groups[2]?.value
            if (txt != null) {
                if (note == 0) buf.append(if (attr && '|' in txt) txt.substringBefore('|') else txt)
                continue
            }
            when (val name = t.groupValues[1].trim().trimStart('+')) {
                "f", "x", "fe" -> note++
                "f*", "x*", "fe*" -> note = maxOf(0, note - 1)
                else -> if (note == 0) when (name) {
                    "w" -> attr = true
                    "w*" -> attr = false
                    "add" -> if (italic) buf.append('[')
                    "add*" -> if (italic) buf.append(']')
                    "wj" -> wj = buf.length
                    "wj*" -> { if (wj >= 0) spans += intArrayOf(wj, buf.length); wj = -1 }
                    else -> if (!name.endsWith("*") && name !in CHARACTER_STYLES) buf.append(' ')  // paragraphs, poetry
                }
            }
        }
    }

    /** Ends the current verse. Text before verse 1 (a psalm's title) is kept for verse 1. */
    private fun flush() {
        if (book == 0 || verse == 0) return
        if (wj >= 0) spans += intArrayOf(wj, buf.length)  // the words of Jesus run on into the next verse
        // Collapse runs of spaces, keeping the span offsets in step.
        val t = StringBuilder(buf.length)
        val map = IntArray(buf.length + 1)
        for (i in buf.indices) {
            val ch = buf[i]
            map[i] = t.length
            if (ch == ' ' || ch == '\t' || ch == '\r' || ch == '\n') { if (t.isNotEmpty() && t.last() != ' ') t.append(' ') }
            else t.append(ch)
        }
        map[buf.length] = t.length
        val text = t.toString().trimEnd()
        val red = ArrayList<IntRange>()
        for ((a0, b0) in spans.map { it[0] to it[1] }) {
            var a = map[a0]; var b = minOf(map[b0], text.length)
            while (a < b && text[a] == ' ') a++
            while (b > a && text[b - 1] == ' ') b--
            if (b <= a) continue
            val last = red.lastOrNull()
            if (last != null && (a <= last.last + 1 || text.substring(last.last + 1, a).isBlank())) red[red.lastIndex] = last.first until b
            else red += a until b
        }
        if (text.isNotEmpty())
            out += SourceVerse(book, chapter, verse, text, listOf(src.remap[Triple(book, chapter, verse)] ?: (chapter to verse)), red)
        buf.setLength(0); spans.clear()
        if (wj >= 0) wj = 0
    }

    companion object {
        val BOOKS = ("GEN EXO LEV NUM DEU JOS JDG RUT 1SA 2SA 1KI 2KI 1CH 2CH EZR NEH EST JOB PSA PRO ECC SNG ISA JER LAM " +
            "EZK DAN HOS JOL AMO OBA JON MIC NAM HAB ZEP HAG ZEC MAL MAT MRK LUK JHN ACT ROM 1CO 2CO GAL EPH PHP COL " +
            "1TH 2TH 1TI 2TI TIT PHM HEB JAS 1PE 2PE 1JN 2JN 3JN JUD REV").split(" ")
        /** Lines whose text isn't part of a verse: titles, headings, introductions, speaker labels. */
        val DROP = setOf("ide", "h", "toc1", "toc2", "toc3", "mt", "mt1", "mt2", "mt3", "ms", "ms1", "ms2", "s", "s1",
            "s2", "s3", "imt", "imt1", "ip", "is", "is1", "ili", "ili1", "cl", "cp", "rem", "sts", "r", "mr", "sr", "sp",
            "periph")
        /** Character styles whose text is kept as it is. */
        val CHARACTER_STYLES = setOf("nd", "wh", "k", "bk", "qs", "tl", "sc", "em", "it", "bd", "pn", "wg", "wa", "ord",
            "sig", "d")
        val LINE_MARKER = Regex("""\\([a-z]+\d*)\b\s*(.*)""")
        val VERSE = Regex("""\\v (\d+)\S*\s?""")
        val TOKEN = Regex("""\\(\+?[a-z]+\d*\*|\+?[a-z]+\d*\s?)|([^\\]+)""")
    }
}
