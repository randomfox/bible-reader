package io.github.randomfox.bible

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Home
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.unit.em
import kotlinx.coroutines.launch
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** Quick Nav bar: centred title, back on the left, translations and home on the right. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun QuickNavBar(db: BibleDb, state: AppState, onBack: (() -> Unit)?) {
    val c = LocalBibleColors.current
    var pick by remember { mutableStateOf(false) }
    CenterAlignedTopAppBar(
        title = { Text("Quick Nav", fontWeight = FontWeight.SemiBold) },
        navigationIcon = {
            if (onBack != null) IconButton(onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") }
        },
        actions = {
            Text(db.translation(state.translationId).code,
                Modifier.clip(RoundedCornerShape(50)).background(c.onBar.copy(alpha = 0.12f))
                    .clickable { pick = true }.padding(horizontal = 10.dp, vertical = 4.dp),
                fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            IconButton({ state.screen = Screen.Reader }) { Icon(Icons.Filled.Home, "Back to reading") }
        },
        colors = TopAppBarDefaults.centerAlignedTopAppBarColors(
            containerColor = c.bar, titleContentColor = c.onBar, actionIconContentColor = c.onBar,
            navigationIconContentColor = c.onBar,
        ),
    )
    if (pick) TranslationDialog(db, state.translationId, { pick = false }, { state.screen = Screen.Library }) {
        pick = false; state.switchTranslation(db, it)
    }
}

/** The grey strip under the bar: testament tabs, or the chosen book's name. */
@Composable
private fun NavStrip(content: @Composable () -> Unit) {
    Surface(color = LocalBibleColors.current.strip, modifier = Modifier.fillMaxWidth().height(44.dp)) { content() }
}

@Composable
private fun StripLabel(text: String, modifier: Modifier = Modifier, selected: Boolean = true) =
    Text(text.uppercase(), modifier, fontSize = 12.sp, letterSpacing = 0.1.em, fontWeight = FontWeight.SemiBold,
        color = if (selected) MaterialTheme.colorScheme.onSurface else LocalBibleColors.current.muted,
        textAlign = TextAlign.Center)

@Composable
fun BooksScreen(db: BibleDb, state: AppState, tab: Int) {
    val c = LocalBibleColors.current
    val tabs = listOf("Old Testament", "New Testament") + if (state.apocrypha) listOf("Apocrypha") else emptyList()
    val pager = rememberPagerState(tab.coerceAtMost(tabs.lastIndex)) { tabs.size }
    // The Apocrypha books the reading translation has; the others are listed greyed out.
    val have = remember(state.translationId, db.translations) { db.bookIds(state.translationId) }
    val scope = rememberCoroutineScope()
    Scaffold(topBar = { QuickNavBar(db, state, onBack = null) }) { pad ->
        Column(Modifier.padding(pad).fillMaxSize()) {
            NavStrip {
                Row(Modifier.fillMaxSize()) {
                    tabs.forEachIndexed { i, label ->
                        val sel = pager.currentPage == i
                        Box(Modifier.weight(1f).fillMaxHeight().clickable { scope.launch { pager.animateScrollToPage(i) } }) {
                            StripLabel(label, Modifier.align(Alignment.Center), sel)
                            if (sel) Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(3.dp).background(c.indicator))
                        }
                    }
                }
            }
            HorizontalPager(pager, Modifier.fillMaxSize()) { page ->
                LazyVerticalGrid(GridCells.Fixed(3), Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp)) {
                    items(db.books.filter { it.tab == page }, key = { it.id }) { b ->
                        val here = b.id == state.book
                        val missing = b.tab == 2 && b.id !in have
                        Text(b.name,
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(6.dp))
                                .clickable(enabled = !missing) {
                                    // A book shown inside another opens there; the rest list their chapters.
                                    if (Apocrypha.isInline(b.id)) state.goTo(b.id, 1) else state.screen = Screen.Chapters(b.id)
                                }
                                .padding(horizontal = 8.dp, vertical = 13.dp),
                            fontSize = 16.sp, maxLines = 1, softWrap = false,
                            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                            color = if (here) c.verseNumber else if (missing) c.muted.copy(alpha = 0.5f)
                                else MaterialTheme.colorScheme.onSurface,
                            fontWeight = if (here) FontWeight.Bold else FontWeight.Normal)
                    }
                }
            }
        }
    }
}

@Composable
fun ChaptersScreen(db: BibleDb, state: AppState, bookId: Int) {
    val c = LocalBibleColors.current
    val book = db.book(bookId)
    val chapters = remember(state.translationId, bookId) {
        db.chapters(state.translationId, state.apocrypha).filter { it.book == bookId }.map { it.chapter }
    }
    val hasNotes = remember(state.translationId, bookId) {
        db.bookNotes(state.translationId, bookId).isNotEmpty() || db.bsbBookNotes(state.translationId, bookId).isNotEmpty()
    }
    Scaffold(topBar = { QuickNavBar(db, state, onBack = { state.screen = Screen.Books(book.tab) }) }) { pad ->
        Column(Modifier.padding(pad).fillMaxSize()) {
            NavStrip {
                Box(Modifier.fillMaxSize()) {
                    StripLabel(book.name, Modifier.align(Alignment.Center))
                    Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(3.dp).background(c.indicator))
                }
            }
            LazyVerticalGrid(GridCells.Fixed(5), Modifier.fillMaxSize(), contentPadding = PaddingValues(8.dp)) {
                items(chapters) { ch ->
                    val here = bookId == state.book && ch == state.chapter
                    Box(Modifier.height(52.dp).clickable { state.goTo(bookId, ch) }, contentAlignment = Alignment.Center) {
                        Box(Modifier.size(40.dp).clip(CircleShape)
                            .background(if (here) c.bar else androidx.compose.ui.graphics.Color.Transparent),
                            contentAlignment = Alignment.Center) {
                            Text("$ch", fontSize = 18.sp, color = if (here) c.onBar else MaterialTheme.colorScheme.onSurface)
                        }
                    }
                }
                if (hasNotes) item(span = { GridItemSpan(maxLineSpan) }) {
                    Text("About the translation of ${book.name} →",
                        Modifier.fillMaxWidth().padding(top = 12.dp).clip(RoundedCornerShape(8.dp))
                            .clickable { state.screen = Screen.BookInfo(bookId) }.padding(12.dp),
                        color = c.verseNumber, fontWeight = FontWeight.Medium)
                }
            }
        }
    }
}

@Composable
fun BookInfoScreen(db: BibleDb, state: AppState, bookId: Int) {
    val book = db.book(bookId)
    val notes = remember(state.translationId, bookId) { db.bookNotes(state.translationId, bookId) }
    val bsb = remember(state.translationId, bookId) { db.bsbBookNotes(state.translationId, bookId) }
    Scaffold(topBar = { BlueBar({ Text(book.name) }, onBack = { state.screen = Screen.Chapters(bookId) }) }) { pad ->
        Column(Modifier.padding(pad).fillMaxSize().verticalScroll(rememberScrollState()).padding(18.dp)) {
            if (notes.isEmpty() && bsb.isEmpty() && db.studyVersion == null) Text("No notes on this book for ${db.translation(state.translationId).name}.",
                color = LocalBibleColors.current.muted)
            StudyArticles(db, state, bookId)
            if (notes.isNotEmpty() && db.studyVersion != null)
                HorizontalDivider(Modifier.padding(vertical = 16.dp), color = LocalBibleColors.current.muted.copy(alpha = 0.3f))
            notes.forEach { Markdown(it) }
            bsb.forEach {
                HorizontalDivider(Modifier.padding(vertical = 16.dp), color = LocalBibleColors.current.muted.copy(alpha = 0.3f))
                Markdown(it)
            }
            Spacer(Modifier.navigationBarsPadding().height(24.dp))
        }
    }
}


@Composable
fun SearchScreen(db: BibleDb, state: AppState) {
    val c = LocalBibleColors.current
    val searchable = db.translations.filter { it.searchable }
    var tid by remember { mutableIntStateOf(state.translationId.takeIf { id -> searchable.any { it.id == id } } ?: searchable.first().id) }
    var hits by remember { mutableStateOf<List<SearchHit>?>(null) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    LaunchedEffect(state.searchQuery, tid) {
        val q = state.searchQuery
        if (q.trim().length < 2) { hits = null; return@LaunchedEffect }
        delay(250)
        hits = withContext(Dispatchers.IO) { runCatching { db.search(q, tid, apocrypha = state.apocrypha) }.getOrDefault(emptyList()) }
    }
    val words = Regex("[\\p{L}\\p{N}']+").findAll(state.searchQuery).map { it.value.lowercase() }.toList()
    Scaffold(topBar = { BlueBar({ Text("Search") }, onBack = { state.screen = Screen.Reader }) }) { pad ->
        Column(Modifier.padding(pad).fillMaxSize()) {
            OutlinedTextField(state.searchQuery, { state.searchQuery = it },
                Modifier.fillMaxWidth().padding(12.dp).focusRequester(focus), singleLine = true,
                placeholder = { Text("Words, or \"an exact phrase\"") },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search), keyboardActions = KeyboardActions())
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                searchable.forEach { t -> FilterChip(t.id == tid, { tid = t.id }, { Text(t.code) }) }
            }
            hits?.let { h ->
                Text(if (h.size >= 500) "First 500 verses" else "${h.size} verses", Modifier.padding(12.dp),
                    color = c.muted, fontSize = 13.sp)
            }
            LazyColumn(Modifier.fillMaxSize()) {
                items(hits.orEmpty(), key = { it.verse.id }) { hit ->
                    val v = hit.verse
                    Column(Modifier.fillMaxWidth().clickable {
                        state.translationId = hit.translationId
                        state.goTo(v.book, v.chapter, v.verse)
                    }.padding(horizontal = 16.dp, vertical = 10.dp)) {
                        Text("${db.book(v.book).name} ${v.chapter}:${v.verse}", color = c.verseNumber,
                            fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                        Text(highlight(v.text.replace("[", "").replace("]", ""), words, c), fontFamily = FontFamily.Serif,
                            fontSize = 16.sp, lineHeight = 22.sp)
                    }
                    HorizontalDivider(color = c.muted.copy(alpha = 0.15f))
                }
            }
        }
    }
}

private fun highlight(text: String, words: List<String>, c: BibleColors): AnnotatedString = buildAnnotatedString {
    append(text)
    val lower = text.lowercase()
    for (w in words) {
        var i = lower.indexOf(w)
        while (i >= 0) {
            val wordStart = i == 0 || !lower[i - 1].isLetterOrDigit()
            if (wordStart) addStyle(SpanStyle(background = c.selected, fontWeight = FontWeight.Bold), i, i + w.length)
            i = lower.indexOf(w, i + w.length)
        }
    }
}

@Composable
fun AboutScreen(db: BibleDb, state: AppState) {
    val c = LocalBibleColors.current
    Scaffold(topBar = { BlueBar({ Text("About") }, onBack = { state.screen = Screen.Reader }) }) { pad ->
        Column(Modifier.padding(pad).fillMaxSize().verticalScroll(rememberScrollState()).padding(18.dp)) {
            Text("Bible Reader", style = MaterialTheme.typography.headlineSmall, color = c.verseNumber)
            val scope = rememberCoroutineScope()
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Version ${Updater.installedName}", Modifier.weight(1f), color = c.muted, fontSize = 14.sp)
                TextButton({ scope.launch { Updater.check(manual = true) } }, enabled = Updater.status != "checking") {
                    Text(if (Updater.status == "checking") "Checking…" else "Check for updates")
                }
            }
            when {
                Updater.available != null -> AppUpdateCard(Modifier.padding(top = 4.dp, bottom = 6.dp))
                Updater.status == "latest" -> Text("This is the latest version.", color = c.muted, fontSize = 14.sp)
                else -> Updater.error?.let { Text(it, color = c.severity[2], fontSize = 14.sp) }
            }
            Surface(Modifier.fillMaxWidth().padding(top = 10.dp), shape = RoundedCornerShape(10.dp), color = c.tile) {
                Text("Made with Claude. The Claude Translation, its notes on the KJV, the judgements about what a " +
                    "passage most likely means, and this app were produced by Claude, Anthropic's AI model. No human " +
                    "scholars have reviewed them, and they will contain mistakes. Use them for reading and comparison, " +
                    "and check any passage that matters against established translations and the original texts.",
                    Modifier.padding(12.dp), color = c.onTile, fontSize = 14.sp, lineHeight = 20.sp)
            }
            Text("Download more translations from ⋮ → Download translations. Read several side by side. Tap a verse to compare it across translations and to see " +
                "where the Claude Translation differs from the KJV, which reading the text most likely means, and why.",
                Modifier.padding(top = 6.dp), lineHeight = 21.sp)
            Text("Internet use", Modifier.padding(top = 16.dp), fontWeight = FontWeight.SemiBold, fontSize = 17.sp)
            Text("The app goes online only on the Translations screen, when you tap Check for updates, and when you " +
                "listen to a recording. Opening the Translations screen fetches small files from GitHub " +
                "(github.com) to see whether a newer Claude Translation or a newer version of this app is published; " +
                "Check for updates fetches the second of them. Updating the app downloads it from GitHub. Tapping Download or Update " +
                "fetches that translation from its publisher: GitHub for the Claude Translation, eBible.org for the KJV, BSB, WEB, YLT and Textus Receptus, and the " +
                "Open Scriptures Hebrew Bible and SBL Greek New Testament projects on GitHub " +
                "(raw.githubusercontent.com) for the Hebrew and Greek, and tyndaleopenresources.com for the study notes. Listening to a recording streams each chapter " +
                "from its publisher as it plays: openbible.com for the BSB read by Bob Souer, eBible.org for the WEB " +
                "read by Winfred Henson. The phone's own voice, which can read any English translation, works " +
                "offline. Nothing else is sent: no account, analytics, ads or tracking. The publisher sees your IP " +
                "address, as with any download. Reading, comparing, notes and search work offline.",
                Modifier.padding(top = 4.dp), lineHeight = 21.sp)
            TextButton({ state.screen = Screen.Markings(Screen.About) }, Modifier.padding(top = 4.dp),
                contentPadding = PaddingValues(0.dp)) {
                Text("What the dots, diamonds and brackets mean →")
            }
            TextButton({ state.screen = Screen.Glossary(Screen.About) }, contentPadding = PaddingValues(0.dp)) {
                Text("Explained words: measures, feasts, peoples and places →")
            }
            TextButton({ state.screen = Screen.Changelog }, contentPadding = PaddingValues(0.dp)) {
                Text("What's new: every change to the app and the Claude Translation →")
            }
            db.translations.forEach { t ->
                HorizontalDivider(Modifier.padding(vertical = 16.dp), color = c.muted.copy(alpha = 0.25f))
                Text("${t.name} (${t.code})", fontWeight = FontWeight.SemiBold, fontSize = 17.sp)
                Text(t.description, Modifier.padding(top = 4.dp), fontSize = 14.sp, lineHeight = 20.sp)
                Text("Licence: ${t.license}", Modifier.padding(top = 6.dp), fontSize = 14.sp, fontWeight = FontWeight.Medium)
                Text(t.attribution, Modifier.padding(top = 4.dp), fontSize = 13.sp, lineHeight = 19.sp, color = c.muted)
            }
            if (db.studyVersion != null) {
                HorizontalDivider(Modifier.padding(vertical = 16.dp), color = c.muted.copy(alpha = 0.25f))
                Text(Study.NAME, fontWeight = FontWeight.SemiBold, fontSize = 17.sp)
                Text("Licence: CC BY-SA 4.0", Modifier.padding(top = 6.dp), fontSize = 14.sp, fontWeight = FontWeight.Medium)
                Text(Study.ATTRIBUTION, Modifier.padding(top = 4.dp), fontSize = 13.sp, lineHeight = 19.sp, color = c.muted)
            }
            Spacer(Modifier.navigationBarsPadding().height(24.dp))
        }
    }
}

/** A book's introduction, summary, themes and people from the study notes; each opens with a tap. */
@Composable
private fun StudyArticles(db: BibleDb, state: AppState, bookId: Int) {
    val c = LocalBibleColors.current
    val articles = remember(bookId, db.studyVersion) { db.studyArticles(bookId) }
    if (articles.isEmpty()) return
    var open by remember(bookId) { mutableStateOf(setOf(0)) }  // the summary starts open
    Text(Study.NAME.uppercase(), color = c.muted, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
    var last: Study.Kind? = null
    articles.forEachIndexed { i, (kind, entry) ->
        val (title, body) = entry
        if (kind != last && kind != Study.Kind.SUMMARY && kind != Study.Kind.INTRO)
            Text(kind.label, Modifier.padding(top = 14.dp), fontWeight = FontWeight.SemiBold, fontSize = 17.sp)
        last = kind
        val name = when (kind) { Study.Kind.SUMMARY -> "At a glance"; Study.Kind.INTRO -> "Introduction"; else -> title }
        val isOpen = i in open
        Text((if (isOpen) "▾ " else "▸ ") + name, Modifier.fillMaxWidth()
            .clickable { open = if (isOpen) open - i else open + i }.padding(vertical = 8.dp),
            color = c.verseNumber, fontSize = 16.sp, fontWeight = FontWeight.Medium)
        if (isOpen) StudyText(body, { r -> state.goTo(r.book, r.c1, r.v1) }, skipTitle = true)
    }
    Text(Study.ATTRIBUTION, Modifier.padding(top = 12.dp), color = c.muted, fontSize = 12.sp, lineHeight = 17.sp)
}
