package io.github.randomfox.bible

import android.util.Xml
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.BaselineShift
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import org.xmlpull.v1.XmlPullParser
import java.io.InputStream
import java.util.zip.ZipInputStream

/**
 * The Tyndale Open Study Notes (Tyndale House Publishers, CC BY-SA 4.0): verse-by-verse study notes, book
 * introductions and summaries, theme articles and profiles of people. Downloaded on the phone from Tyndale's own
 * site, read and kept in the library; shown unchanged, with their formatting turned into the app's text styles.
 *
 * Each note is keyed to a passage in English (KJV) numbering, e.g. Gen.1.1-2.3, and is shown with every verse whose
 * KJV keys fall in it, in any translation.
 */
object Study {
    const val URL = "https://tyndaleopenresources.com/wp-content/themes/tyndale-openresources/files/tyndale_open-studynotes.zip"
    const val HOST = "tyndaleopenresources.com"
    const val NAME = "Tyndale Open Study Notes"
    const val ATTRIBUTION = "Tyndale Open Study Notes, © 2022 Tyndale House Publishers, licensed under CC BY-SA 4.0 " +
        "(https://creativecommons.org/licenses/by-sa/4.0/). Available free at https://www.tyndaleopenresources.com. " +
        "Shown unchanged; only the layout is the app's."
    /** Bump when the way the files are read changes, so an installed copy offers Update. */
    const val VERSION = "1"

    /** Tyndale's book codes, in book order (ids 1-66). */
    private val CODES = listOf("Gen", "Exod", "Lev", "Num", "Deut", "Josh", "Judg", "Ruth", "1Sam", "2Sam", "1Kgs",
        "2Kgs", "1Chr", "2Chr", "Ezra", "Neh", "Esth", "Job", "Ps", "Pr", "Eccl", "Song", "Isa", "Jer", "Lam", "Ezek",
        "Dan", "Hos", "Joel", "Amos", "Obad", "Jon", "Mic", "Nah", "Hab", "Zeph", "Hagg", "Zech", "Mal", "Matt", "Mark",
        "Luke", "John", "Acts", "Rom", "1Cor", "2Cor", "Gal", "Eph", "Phil", "Col", "1Thes", "2Thes", "1Tim", "2Tim",
        "Titus", "Phlm", "Heb", "Jas", "1Pet", "2Pet", "1Jn", "2Jn", "3Jn", "Jude", "Rev")
    private val BOOK = CODES.withIndex().associate { (i, c) -> c to i + 1 } + ("2Macc" to 80)

    /** The kinds of entry, as stored; the order is the order they are listed in on a book's page. */
    enum class Kind(val file: String, val label: String) {
        SUMMARY("BookIntroSummaries.xml", "At a glance"), INTRO("BookIntros.xml", "Introduction"),
        THEME("ThemeNotes.xml", "Themes"), PROFILE("Profiles.xml", "People"), NOTE("StudyNotes.xml", "Study notes"),
    }

    /** A passage: book, from chapter:verse, to chapter:verse. */
    data class Passage(val book: Int, val c1: Int, val v1: Int, val c2: Int, val v2: Int)

    /** One entry as read from the files: its kind, title (none for verse notes), passages and body (XHTML). */
    class Entry(val kind: Kind, val title: String, val refs: List<Passage>, val body: String)

    private val REF = Regex("""(\w+)\.(\d+)\.(\d+)(?:-(?:(\d+)\.)?(\d+))?""")

    /** A Tyndale reference such as Gen.1.1, Gen.1.3-13 or Gen.1.1-2.3; null for one that spans books or isn't known. */
    fun passage(ref: String): Passage? {
        val m = REF.matchEntire(ref.trim()) ?: return null
        val b = BOOK[m.groupValues[1]] ?: return null
        val c1 = m.groupValues[2].toInt(); val v1 = m.groupValues[3].toInt()
        val c2 = m.groupValues[4].toIntOrNull() ?: c1
        val v2 = m.groupValues[5].toIntOrNull() ?: v1
        return Passage(b, c1, v1, c2, v2)
    }

    /** Reads every entry from the downloaded zip. */
    fun read(zip: InputStream): List<Entry> {
        val out = ArrayList<Entry>(17_500)
        ZipInputStream(zip).use { z ->
            while (true) {
                val e = z.nextEntry ?: break
                val kind = Kind.entries.firstOrNull { e.name.endsWith("/" + it.file) || e.name == it.file } ?: continue
                readFile(z.readBytes().decodeToString(), kind, out)
            }
        }
        return out
    }

    /** The text between <tag> and </tag> in one item, or null. Plain string search: Android's regex is slow here. */
    private fun between(item: String, tag: String): String? {
        val i = item.indexOf("<$tag>").takeIf { it >= 0 } ?: return null
        val j = item.indexOf("</$tag>", i).takeIf { it >= 0 } ?: return null
        return item.substring(i + tag.length + 2, j)
    }

    private fun readFile(xml: String, kind: Kind, out: MutableList<Entry>) {
        var at = 0
        while (true) {
            val start = xml.indexOf("<item ", at).takeIf { it >= 0 } ?: break
            val end = xml.indexOf("</item>", start).takeIf { it >= 0 } ?: break
            at = end + 7
            val item = xml.substring(start, end)
            val refs = between(item, "refs").orEmpty().split(',').mapNotNull { passage(it) }
            val body = between(item, "body")?.trim() ?: continue
            if (refs.isEmpty()) continue
            out += Entry(kind, between(item, "title")?.trim().orEmpty(), refs, body)
        }
    }

    /** One paragraph of a rendered entry, with how it is laid out. */
    class Para(val text: AnnotatedString, val style: String)

    /**
     * Turns an entry's XHTML into paragraphs: Bible excerpts and italics in italic, the passage a note is on in bold,
     * the divine name and small capitals in capitals, and references as links that open the passage.
     */
    fun render(body: String, c: BibleColors, onRef: (Passage) -> Unit): List<Para> {
        val p = Xml.newPullParser()
        p.setInput(("<body>" + body + "</body>").reader())
        val paras = ArrayList<Para>()
        var builder: AnnotatedString.Builder? = null
        var pClass = ""
        val stack = ArrayList<Pair<String, Int>>()  // (class, pushStyle count) per open span or link
        val small = ArrayList<Boolean>()  // inside small capitals: upper-case the text
        while (true) {
            when (p.next()) {
                XmlPullParser.END_DOCUMENT -> break
                XmlPullParser.START_TAG -> when (p.name) {
                    "p" -> { builder = AnnotatedString.Builder(); pClass = p.getAttributeValue(null, "class").orEmpty() }
                    "span" -> {
                        val b = builder ?: continue
                        val cls = p.getAttributeValue(null, "class").orEmpty()
                        val style = spanStyle(cls, c)
                        if (style != null) b.pushStyle(style)
                        stack += cls to (if (style != null) 1 else 0)
                        small += cls.endsWith("sc") || cls.contains("divine-name") || (small.lastOrNull() == true)
                    }
                    "a" -> {
                        val b = builder ?: continue
                        val ref = p.getAttributeValue(null, "href").orEmpty().removePrefix("?bref=")
                        val target = passage(ref)
                        if (target != null) {
                            b.pushLink(LinkAnnotation.Clickable(ref, TextLinkStyles(SpanStyle(color = c.verseNumber))) {
                                onRef(target)
                            })
                            stack += "a" to -1
                        } else stack += "a" to 0
                        small += small.lastOrNull() == true
                    }
                }
                XmlPullParser.TEXT -> builder?.append(p.text.let { if (small.lastOrNull() == true) it.uppercase() else it })
                XmlPullParser.END_TAG -> when (p.name) {
                    "p" -> { builder?.let { paras += Para(it.toAnnotatedString(), pClass) }; builder = null }
                    "span", "a" -> {
                        val (_, n) = stack.removeLastOrNull() ?: continue
                        small.removeLastOrNull()
                        if (n == 1) builder?.pop()
                        if (n == -1) builder?.pop()
                    }
                }
            }
        }
        return paras
    }

    private fun spanStyle(cls: String, c: BibleColors): SpanStyle? = when {
        cls == "sn-ref" -> SpanStyle(fontWeight = FontWeight.Bold, color = c.verseNumber)
        cls == "sn-excerpt-roman" -> SpanStyle(fontStyle = FontStyle.Normal)
        cls.startsWith("sn-excerpt") || cls == "ital" || cls == "divine-name-ital" -> SpanStyle(fontStyle = FontStyle.Italic)
        cls == "bold" || cls == "bold-era" || cls == "intro-h2" -> SpanStyle(fontWeight = FontWeight.Bold)
        cls == "ital-bold" -> SpanStyle(fontWeight = FontWeight.Bold, fontStyle = FontStyle.Italic)
        cls.endsWith("sc") || cls.contains("divine-name") || cls.contains("era") -> SpanStyle(fontSize = 0.82.em)
        cls == "sup" -> SpanStyle(baselineShift = BaselineShift.Superscript, fontSize = 0.75.em)
        cls == "sub" -> SpanStyle(baselineShift = BaselineShift.Subscript, fontSize = 0.75.em)
        cls == "hebrew" || cls == "greek" || cls == "aramaic" || cls == "latin" -> SpanStyle(fontStyle = FontStyle.Italic)
        else -> null
    }
}

/** An entry's paragraphs, laid out by their class: headings bold, lists indented, poetry further in. */
@Composable
fun StudyText(body: String, onRef: (Study.Passage) -> Unit, fontSize: Int = 16, skipTitle: Boolean = false) {
    val c = LocalBibleColors.current
    val paras = androidx.compose.runtime.remember(body) { Study.render(body, c, onRef) }
    Column {
        for (p in paras) {
            val s = p.style
            if (skipTitle && s.endsWith("-title") && !s.contains("refs")) continue
            val heading = s.endsWith("-h1") || s.endsWith("-h2") || s.endsWith("-title")
            val indent = when {
                s.contains("poetry-2") || s.endsWith("list-3") -> 36.dp
                s.contains("poetry") || s.endsWith("list-2") -> 24.dp
                s.contains("list") || s.contains("extract") || s.endsWith("-refs") -> 12.dp
                else -> 0.dp
            }
            val top = when { heading -> 12.dp; s.endsWith("-sp") -> 10.dp; else -> 6.dp }
            Text(p.text, Modifier.padding(start = indent, top = top),
                fontFamily = if (heading) FontFamily.SansSerif else FontFamily.Serif,
                fontWeight = if (heading) FontWeight.SemiBold else FontWeight.Normal,
                fontSize = (if (heading) fontSize + 1 else fontSize).sp, lineHeight = (fontSize * 1.5f).sp,
                color = if (s.endsWith("refs-title")) c.muted else androidx.compose.ui.graphics.Color.Unspecified)
        }
    }
}
