package io.github.randomfox.bible

import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** The annotation [renderText] puts on an explained word; its value is the glossary entry's id. */
const val WORD_TAG = "word"

/** One stretch of an explained word's underline: a word broken over two lines has two. */
private class Underline(val left: Float, val right: Float, val top: Float, val bottom: Float, val baseline: Float)

private fun underlines(l: TextLayoutResult, from: Int, to: Int): List<Underline> {
    val out = ArrayList<Underline>(1)
    var line = -1
    var left = 0f
    var right = 0f
    fun close() {
        if (line >= 0) out += Underline(left, right, l.getLineTop(line), l.getLineBottom(line), l.getLineBaseline(line))
    }
    for (i in from until to.coerceAtMost(l.layoutInput.text.length)) {
        val box = l.getBoundingBox(i)
        val at = l.getLineForOffset(i)
        if (at != line) { close(); line = at; left = box.left; right = box.right }
        else { left = minOf(left, box.left); right = maxOf(right, box.right) }
    }
    close()
    return out
}

/**
 * A verse's text. A word the glossary explains (marked by [renderText]) gets a dotted underline, and a tap on it
 * calls [onWord] with the entry's id; a tap anywhere else calls [onTap]. Text without such words is drawn plainly,
 * and its taps go to whatever is behind it.
 */
@Composable
fun ExplainedText(text: AnnotatedString, style: TextStyle, onWord: (Int) -> Unit = {}, onTap: () -> Unit = {}) {
    val words = remember(text) { text.getStringAnnotations(WORD_TAG, 0, text.length) }
    if (words.isEmpty()) {
        Text(text, Modifier.fillMaxWidth(), style = style)
        return
    }
    val color = LocalBibleColors.current.muted
    var layout by remember { mutableStateOf<TextLayoutResult?>(null) }
    Text(text, Modifier.fillMaxWidth()
        .drawBehind {
            val l = layout ?: return@drawBehind
            val dots = PathEffect.dashPathEffect(floatArrayOf(1.5.dp.toPx(), 2.5.dp.toPx()))
            for (w in words) for (u in underlines(l, w.start, w.end)) {
                val y = u.baseline + 3.dp.toPx()
                drawLine(color, Offset(u.left, y), Offset(u.right, y), strokeWidth = 1.5.dp.toPx(), pathEffect = dots)
            }
        }
        .pointerInput(text) {
            detectTapGestures { at ->
                val l = layout
                val slack = 6.dp.toPx()
                val hit = if (l == null) null else words.firstOrNull { w ->
                    underlines(l, w.start, w.end).any {
                        at.x >= it.left - slack && at.x <= it.right + slack && at.y >= it.top && at.y <= it.bottom
                    }
                }
                if (hit != null) onWord(hit.item.toInt()) else onTap()
            }
        }, style = style, onTextLayout = { layout = it })
}

/** The note on one explained word, shown when the word is tapped. */
@Composable
fun WordDialog(db: BibleDb, state: AppState, tid: Int, id: Int, onDismiss: () -> Unit) {
    val entry = remember(tid, id) { db.glossaryEntry(tid, id) }
    if (entry == null) { onDismiss(); return }
    AlertDialog(onDismiss,
        confirmButton = { TextButton(onDismiss) { Text("OK") } },
        dismissButton = { TextButton({ onDismiss(); state.screen = Screen.Glossary(Screen.Reader) }) { Text("All words") } },
        title = { Text(entry.term) },
        text = { Text(entry.note, fontSize = 16.sp, lineHeight = 23.sp) })
}

@Composable
fun GlossaryRow(e: GlossaryEntry) {
    val c = LocalBibleColors.current
    Column(Modifier.fillMaxWidth().padding(vertical = 7.dp)) {
        Text(e.term, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, color = c.verseNumber)
        Text(e.note, Modifier.padding(top = 2.dp), fontSize = 14.sp, lineHeight = 20.sp)
    }
}

/** Every word the Claude Translation explains, in alphabetical order. */
@Composable
fun GlossaryScreen(db: BibleDb, state: AppState, back: Screen) {
    val c = LocalBibleColors.current
    val entries = remember(db.translations) { db.glossary(BibleDb.CORE_ID) }
    Scaffold(topBar = { BlueBar({ Text("Explained words") }, onBack = { state.screen = back }) }) { pad ->
        LazyColumn(Modifier.padding(pad).fillMaxSize(), contentPadding = PaddingValues(18.dp)) {
            item {
                Text(if (entries.isEmpty()) "The Claude Translation installed here has no explained words yet. Update it " +
                    "under ⋮ → Download translations."
                else "Measures, money, feasts, offerings, peoples and places that a first-time reader may not know. " +
                    "In the Claude Translation these words have a dotted underline where they first come up in a " +
                    "chapter (or in a book, for the common ones). Tap one to read its note. The notes are a reading " +
                    "aid and not part of the text; sizes and values are modern estimates. Turn the underlines off " +
                    "under ⋮ → Explain unfamiliar words.",
                    Modifier.padding(bottom = 10.dp), fontSize = 14.sp, lineHeight = 20.sp, color = c.muted)
            }
            items(entries, key = { it.id }) { GlossaryRow(it) }
            item { Text("", Modifier.navigationBarsPadding()) }
        }
    }
}
