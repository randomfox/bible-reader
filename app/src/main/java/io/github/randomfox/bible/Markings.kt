package io.github.randomfox.bible

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp

/** What each mark beside or inside a verse means, each shown the way the reader draws it. */
@Composable
fun MarkingsScreen(state: AppState, back: Screen) {
    val c = LocalBibleColors.current
    Scaffold(topBar = { BlueBar({ Text("Verse markings") }, onBack = { state.screen = back }) }) { pad ->
        Column(Modifier.padding(pad).fillMaxSize().verticalScroll(rememberScrollState()).padding(18.dp)) {
            Text("Tap any verse to see its notes and to compare it across translations.", lineHeight = 21.sp)

            Section("After a verse")
            Mark(sample(c, 13, "I can do all things through Him Who strengthens me.") { differenceMark(c, 1) },
                "Philippians 4:13", "Light dot: a nuance",
                "The Claude Translation differs from the KJV here in a small way: an old word updated, a closer " +
                    "word sense, a name spelled differently. Here the KJV's \"Christ\" isn't in the Greek.")
            Mark(sample(c, 13, "You shall not murder.") { differenceMark(c, 2) },
                "Exodus 20:13", "Amber dot: a notable difference",
                "Big enough to notice in reading: a different sense of a key word, or words the oldest " +
                    "manuscripts lack. The KJV has \"Thou shalt not kill\".")
            Text("A red dot would mark a major difference, one that changes what the passage says. All 13 of " +
                "those are also contested passages, so they show the purple diamond instead. A dot's colour is " +
                "the most serious difference recorded for the verse; tap the verse and open Notes to read each one.",
                Modifier.padding(top = 2.dp, bottom = 6.dp), fontSize = 14.sp, lineHeight = 20.sp, color = c.muted)
            Mark(sample(c, 14, "Therefore the Lord Himself will give you a sign. Behold, the young woman is pregnant…") {
                contestedMark(c) }, "Isaiah 7:14", "Purple diamond: a contested passage",
                "Scholars still debate what the passage means. Its note gives the reading chosen, how confident " +
                    "that choice is (high, medium or low), the reasons from the context, and the other possible " +
                    "meanings.")
            Mark(sample(c, 13, "would you wait for them until they were grown? … it is far more bitter for me than for you…") {
                bsbMark(c) }, "Ruth 1:13", "Green ring: a difference from the BSB",
                "The Claude Translation is also compared verse by verse with the Berean Standard Bible, a modern " +
                    "translation with a similar aim. The ring marks a verse where the two differ in meaning, not just " +
                    "in wording; here the BSB has \"it grieves me very much for your sakes\". Tap the verse and open " +
                    "Notes to read why, under Differences from the BSB. A verse can carry both a dot and a ring. The " +
                    "BSB has no Apocrypha, so those books have no rings.")
            Mark(sample(c, 1, "Blessed is the man who does not walk in the counsel of the wicked…") { userNoteMark(c) },
                null, "Pencil: your note",
                "You wrote a note on this verse. Tap the verse to read or edit it, or see them all under ⋮ → My notes.")
            Mark(buildAnnotatedString { verseNumber(21, c); missingVerse(c) },
                "Matthew 17:21", "Not in the source text",
                "The KJV has a verse here, but the Greek or Hebrew this translation follows doesn't. The note says why.")

            Section("Inside the Claude Translation")
            Mark(plain(c, 9, "[[Now when He rose early on the first day of the week, He appeared first to Mary Magdalene…"),
                "Mark 16:9", "Double brackets [[ ]]: a later addition",
                "Passages the earliest manuscripts lack, which scholars think were added later but which have long " +
                    "been read as Scripture: the shorter and longer endings of Mark (after 16:8, and 16:9–20), Luke " +
                    "22:43–44, the first half of Luke 23:34, and John 7:53–8:11. " +
                    "They are translated in full.")
            Mark(plain(c, 51, "While He blessed them, He parted from them [and was carried up into heaven]."),
                "Luke 24:51", "Single brackets [ ]: words in doubt",
                "Words found in some important manuscripts but not others, where the evidence is evenly divided, as " +
                    "in Luke 22:19–20, 24:40, 24:51–52, Ephesians 1:1 and Colossians 3:6. In 1 Samuel 13:1, " +
                    "[number missing] marks a number the Hebrew " +
                    "text has lost.")
            Mark(plain(c, 16, "For God so loved the world that He gave His only Son, that whoever believes in Him…"),
                "John 3:16", "Capitals: He, His, You, My, Who",
                "Pronouns for God, Jesus or the Holy Spirit are capitalised as a reading aid. Hebrew and Greek have " +
                    "no capital letters, so this isn't part of the text. In Old Testament prophecy it is done only " +
                    "where the New Testament applies the passage to Jesus.")
            val omer = "(An omer is a tenth of an ephah.)"
            Mark(buildAnnotatedString {
                verseNumber(36, c)
                append(renderText(omer, false, words = listOf(Word(omer.indexOf("omer").let { it until it + 4 }, 0, true))))
            }, "Exodus 16:36", "Dotted underline: a word explained",
                "Measures, money, feasts, offerings, peoples and places that a first-time reader may not know have " +
                    "a short note. The word is underlined where it first comes up in a chapter (or in a book, for " +
                    "the common ones). Where the text explains a word itself, as here, the underline is on that verse " +
                    "and the note adds today's units: an omer is about 2.2 litres, or 2 quarts. Tap the word to read " +
                    "its note, or tap the verse and open Notes. The whole list is under About → Explained words. The notes are a " +
                    "reading aid and not part of the text. Turn the underlines off under ⋮ → Explain unfamiliar words.")
            Mark(plain(c, 1, "There was a man from the hill country of Ephraim whose name was Micaiah."),
                "Judges 17:1", "Names",
                "Names follow the Hebrew and Greek, so some are spelled differently from the KJV, which has Micah here.")

            Section("Red letters")
            val john = "Jesus said to her, \"Go, call your husband, and come here.\""
            Mark(buildAnnotatedString {
                verseNumber(16, c); append(renderText(john, false, listOf(john.indexOf('"') until john.length), c.wordsOfJesus))
            }, "John 4:16", "Red: the words of Jesus",
                "The Claude Translation, the KJV and the WEB print the words of Jesus in red, including where someone " +
                    "else quotes Him. In the Claude Translation, its own quotation marks set where each speech starts " +
                    "and ends, and the World English Bible's red-letter edition says who is speaking. The KJV and the " +
                    "WEB are marked as eBible.org publishes them. The BSB and YLT files have no such marking. Turn it " +
                    "off under ⋮ → Words of Jesus in red.")

            Section("The Apocrypha")
            Mark(buildAnnotatedString {
                withStyle(SpanStyle(color = c.addition, fontWeight = FontWeight.SemiBold, fontSize = 0.6.em,
                    letterSpacing = 0.08.em, fontFamily = FontFamily.SansSerif)) { append("ADDITION A: MORDECAI'S DREAM · FROM THE GREEK\n") }
                verseNumber("11:2", c)
                append("In the second year of the reign of Artexerxes the great…")
            }, "Esther 1, KJV", "Green bar: an addition from the Greek",
                "With ⋮ → Show the Apocrypha on, Quick Nav gets an Apocrypha tab, and its books come between the " +
                    "Testaments, as in the KJV of 1611. Five of them belong inside other books in the Greek Bible, so " +
                    "they are shown there, under a green heading with a bar down the left: the six additions to " +
                    "Esther, the Prayer of Azariah and Song of the Three after Daniel 3:23, Susanna and Bel as Daniel " +
                    "13 and 14, and Psalm 151. Their verses keep each translation's own numbering, such as the KJV's " +
                    "11:2 for the Rest of Esther. Books a translation doesn't have are greyed out in the tab.")

            Section("In a note")
            Text(buildAnnotatedString {
                append("Each note has a ")
                withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) { append("severity") }
                append(" (nuance, notable or major) and a ")
                withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) { append("cause") }
                append(": Manuscript (the Hebrew or Greek texts differ), Meaning (the translations say different " +
                    "things), Interpretation (the words allow more than one reading), Word sense (a better sense " +
                    "of a word), Archaic English (the KJV's English has changed meaning) or Name.")
            }, fontSize = 14.sp, lineHeight = 20.sp)
            Text("A name in parentheses after a pronoun, as in \"he (Elhanan)\", says who is meant. It isn't part " +
                "of the text. \"Either reading\" means the KJV's wording is just as valid.",
                Modifier.padding(top = 8.dp), fontSize = 14.sp, lineHeight = 20.sp)

            Section("In other translations")
            Mark(buildAnnotatedString {
                verseNumber(1, c); append(renderText("The LORD [is] my shepherd; I shall not want.", true))
            }, "Psalm 23:1, KJV", "Italics in the KJV and YLT",
                "Words the translators added to make the English read, with nothing matching them in the Hebrew " +
                    "or Greek. The old printings set them in italics.")
            Mark(plain(c, 24, "עִנָּ֖ה בַדֶּ֥רֶךְ כחו(K) [Q: כֹּחִ֗י] קִצַּ֥ר יָמָֽי׃", rtl = true),
                "Psalm 102:24, Hebrew & Greek", "(K) and [Q: ] in the Hebrew",
                "In some places the Hebrew Bible is read aloud differently from how it is written. (K), for ketiv, " +
                    "marks the written word, here \"his strength\". The reading tradition, the qere, follows in " +
                    "[Q: ], here \"my strength\". The Hebrew reads right to left.")
            Mark(buildAnnotatedString {
                withStyle(SpanStyle(color = c.muted, fontWeight = FontWeight.Bold, fontSize = 0.7.em,
                    fontFamily = FontFamily.SansSerif)) { append("KJV 4:1  ") }
                append("For, behold, the day cometh, that shall burn as an oven…")
            }, "Malachi 3:19, compared with the KJV", "A reference before a compared verse",
                "When you compare translations, a chapter and verse before a line means that translation numbers " +
                    "the verse differently. Here the Hebrew's Malachi 3:19 is the KJV's 4:1. \"Not in this text\" " +
                    "means it has no verse there.")
            Spacer(Modifier.navigationBarsPadding().height(24.dp))
        }
    }
}

private fun sample(c: BibleColors, n: Int, text: String, mark: AnnotatedString.Builder.() -> Unit) =
    buildAnnotatedString { verseNumber(n, c); append(text); mark() }

private fun plain(c: BibleColors, n: Int, text: String, rtl: Boolean = false) =
    if (rtl) buildAnnotatedString { append(text) } else buildAnnotatedString { verseNumber(n, c); append(text) }

@Composable
private fun Section(title: String) = Text(title.uppercase(), Modifier.padding(top = 22.dp, bottom = 6.dp),
    color = LocalBibleColors.current.muted, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 0.08.em)

@Composable
private fun Mark(example: AnnotatedString, ref: String?, title: String, explanation: String) {
    val c = LocalBibleColors.current
    val hebrew = isHebrew(example.text)
    Column(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
        Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(8.dp), color = MaterialTheme.colorScheme.surfaceContainerLow) {
            Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                ExplainedText(example, TextStyle(fontFamily = FontFamily.Serif,
                    fontSize = (if (hebrew) 20 else 17).sp, lineHeight = 25.sp,
                    color = MaterialTheme.colorScheme.onBackground,
                    textDirection = if (hebrew) TextDirection.Rtl else TextDirection.Content))
                if (ref != null) Text(ref, Modifier.padding(top = 2.dp), fontSize = 12.sp, color = c.muted)
            }
        }
        Text(title, Modifier.padding(top = 6.dp), fontWeight = FontWeight.SemiBold, fontSize = 15.sp, color = c.verseNumber)
        Text(explanation, Modifier.padding(top = 2.dp), fontSize = 14.sp, lineHeight = 20.sp)
    }
}
