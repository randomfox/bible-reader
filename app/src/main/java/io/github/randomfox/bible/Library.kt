package io.github.randomfox.bible

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.lifecycle.repeatOnLifecycle
import org.json.JSONObject
import java.security.MessageDigest
import java.util.zip.GZIPInputStream
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/**
 * Downloads translations from their publishers (eBible.org, and GitHub for the Hebrew and Greek), reads them on the
 * phone and installs them. Nothing is fetched until the reader taps Download. Downloads outlive the screen.
 */
class Library(private val context: Context, private val db: BibleDb) {
    /** The translations on offer. Built into the app, so the Translations screen needs no connection. */
    val catalog: List<CatalogEntry> = CATALOG
    var error by mutableStateOf<String?>(null)
        private set
    /** Download progress per translation id: 0..1 while downloading, null when idle. */
    val progress = mutableStateMapOf<Int, Float>()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    init { File(context.filesDir, "catalog.json").delete() }  // left by 0.4 and earlier, which fetched a catalog

    /**
     * Set after a failed connection. The app can't tell "offline" from "network switched off for this app"
     * (GrapheneOS's Network permission reports itself as granted), so the screen offers the app's settings.
     */
    var networkBlocked by mutableStateOf(false)
        private set

    /** The published Claude Translation pack, once [checkCt] has fetched ct.json. */
    var ctLatest by mutableStateOf<CtRelease?>(null)
        private set

    /** Fetches ct.json from the latest Claude Translation release (a few hundred bytes) to see whether it differs. */
    suspend fun checkCt() = withContext(Dispatchers.IO) {
        try {
            val o = JSONObject(get(CtPack.LATEST).use { it.readBytes().decodeToString() })
            ctLatest = CtRelease(o.getString("version"), o.getLong("size"), o.getString("sha256"), o.getInt("pack_format"),
                o.getString("url")).takeIf { it.format == BibleDb.PACK_FORMAT && it.url.startsWith(CtPack.RELEASES) }
        } catch (_: Exception) {
            // Offline, or nothing published yet: the built-in copy stays, with no message.
        }
    }

    fun download(e: CatalogEntry) {
        val source = e.source ?: return
        if (progress[e.id] != null) return
        progress[e.id] = 0f
        scope.launch {
            val tmp = File(context.cacheDir, "${e.code}.download")
            try {
                if (source == CtPack) {
                    installCt(tmp) { progress[e.id] = it * 0.9f }
                    error = null
                    networkBlocked = false
                    return@launch
                }
                val verses = when (source) {
                    CtPack -> error("unreachable")
                    is Vpl -> {
                        fetch(source.url, tmp) { progress[e.id] = it * 0.8f }
                        val ids = db.books.associate { it.code to it.id }
                        tmp.inputStream().buffered().use { SourceReader.vpl(it, source, ids) }
                    }
                    is Usfm -> {
                        fetch(source.url, tmp) { progress[e.id] = it * 0.8f }
                        tmp.inputStream().buffered().use { SourceReader.usfm(it, source, e.markup == "italic") }
                            .let { if (source.apocrypha.containsKey("DAG")) Apocrypha.arrangeWeb(it) else it }
                    }
                    Original -> original { progress[e.id] = it * 0.9f }
                }
                // Publishers' files can change, so there is no checksum to compare; check the text is whole instead.
                check(verses.size >= 7_900 && verses.map { it.book }.filter { it <= 66 }.toSet().size >= 27) {
                    "The file from ${e.host} didn't hold a whole text. Try again later."
                }
                progress[e.id] = 1f
                db.install(e, verses)
                error = null
                networkBlocked = false
            } catch (ex: Exception) {
                val known = ex is IllegalStateException || ex is IllegalArgumentException
                error = "${e.name}: " + (ex.message?.takeIf { known }
                    ?: "download from ${e.host} failed. Check your connection, or whether network access is allowed for this app.")
                if (!known) networkBlocked = true
            } finally {
                tmp.delete()
                progress.remove(e.id)
            }
        }
    }

    /** Downloads the Tyndale Open Study Notes from Tyndale's site and installs them. Progress is kept under [STUDY]. */
    fun downloadStudy() {
        if (progress[STUDY] != null) return
        progress[STUDY] = 0f
        scope.launch {
            val tmp = File(context.cacheDir, "study.download")
            try {
                fetch(Study.URL, tmp) { progress[STUDY] = it * 0.7f }
                val entries = tmp.inputStream().buffered().use { Study.read(it) }
                check(entries.count { it.kind == Study.Kind.NOTE } >= 15_000 && entries.count { it.kind == Study.Kind.INTRO } >= 60) {
                    "The file from ${Study.HOST} didn't hold the whole set of notes. Try again later."
                }
                progress[STUDY] = 1f
                db.installStudy(entries, Study.VERSION)
                error = null
                networkBlocked = false
            } catch (ex: Exception) {
                val known = ex is IllegalStateException || ex is IllegalArgumentException
                error = "${Study.NAME}: " + (ex.message?.takeIf { known }
                    ?: "download from ${Study.HOST} failed. Check your connection, or whether network access is allowed for this app.")
                if (!known) networkBlocked = true
            } finally {
                tmp.delete()
                progress.remove(STUDY)
            }
        }
    }

    companion object {
        /** The key in [progress] for the study notes, which are not a translation. */
        const val STUDY = -1
    }

    /** Downloads the published Claude Translation pack, checks its SHA-256 and installs it over the built-in copy. */
    private fun installCt(tmp: File, onProgress: (Float) -> Unit) {
        val ct = ctLatest ?: error("Couldn't find the published Claude Translation. Try again.")
        val sha = MessageDigest.getInstance("SHA-256")
        val raw = File(context.cacheDir, "CT.db")
        try {
            fetch(ct.url, tmp) { onProgress(it) }
            tmp.inputStream().use { input ->
                val buf = ByteArray(1 shl 16)
                while (true) { val n = input.read(buf); if (n < 0) break; sha.update(buf, 0, n) }
            }
            check(sha.digest().joinToString("") { "%02x".format(it) } == ct.sha256) { "The download was damaged. Try again." }
            GZIPInputStream(tmp.inputStream()).use { input -> raw.outputStream().use { input.copyTo(it, 1 shl 16) } }
            db.install(raw)
            WhatsNew.afterCtUpdate(context, db)
        } finally {
            raw.delete()
        }
    }

    /** The Hebrew and Greek, one book per file, keyed through the Claude Translation, which shares their numbering. */
    private fun original(onProgress: (Float) -> Unit): List<SourceVerse> {
        val keys = db.keysByReference(BibleDb.CORE_ID)
        val k = { b: Int, c: Int, v: Int -> keys[Triple(b, c, v)].orEmpty() }
        val files = Original.files
        val out = ArrayList<SourceVerse>(31_200)
        val ot = Original.OT.size
        val nt = Original.NT.size
        files.forEachIndexed { i, url ->
            val bytes = get(url).use { it.readBytes() }
            out += when {
                i < ot -> SourceReader.oshb(bytes.inputStream(), i + 1, k)
                i < ot + nt -> SourceReader.sblgnt(bytes.inputStream(), i + 1, k)
                else -> {
                    val have = out.filter { it.book == 45 && it.chapter == 16 }.map { it.verse }.toSet()
                    SourceReader.romansDoxology(bytes.inputStream(), k).filter { it.verse !in have }
                }
            }
            onProgress((i + 1f) / files.size)
        }
        out.sortWith(compareBy({ it.book }, { it.chapter }, { it.verse }))
        return out
    }

    private fun fetch(url: String, to: File, onProgress: (Float) -> Unit) {
        val conn = open(url)
        val size = conn.contentLengthLong
        conn.inputStream.use { input ->
            to.outputStream().use { out ->
                val buf = ByteArray(1 shl 16)
                var done = 0L
                while (true) {
                    val n = input.read(buf)
                    if (n < 0) break
                    out.write(buf, 0, n); done += n
                    if (size > 0) onProgress((done.toFloat() / size).coerceAtMost(1f))
                }
            }
        }
    }

    private fun open(url: String) = (URL(url).openConnection() as HttpURLConnection).apply {
        connectTimeout = 15_000; readTimeout = 30_000; instanceFollowRedirects = true
        check(responseCode == 200) { "${URL(url).host} returned $responseCode." }
    }

    private fun get(url: String) = open(url).inputStream
}

@Composable
fun LibraryScreen(db: BibleDb, state: AppState, library: Library) {
    val c = LocalBibleColors.current
    val context = androidx.compose.ui.platform.LocalContext.current
    // Ask whether a different Claude Translation is published, on open and whenever the screen comes back.
    val lifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current
    LaunchedEffect(lifecycle) {
        lifecycle.repeatOnLifecycle(androidx.lifecycle.Lifecycle.State.RESUMED) { library.checkCt(); Updater.check() }
    }
    val installed = db.translations
    val entries = library.catalog.map { e -> installed.firstOrNull { it.id == e.id && e.bundled }
        ?.let { e.copy(name = it.name, description = it.description, license = it.license) } ?: e } +
        installed.filter { t -> library.catalog.none { it.id == t.id } }.map {
            CatalogEntry(it.id, it.code, it.name, it.language, it.description, it.license, it.attribution, "keep",
                it.searchable, 999, "kjv", it.version, 0.0, "", null)
        }
    Scaffold(topBar = { BlueBar({ Text("Translations") }, onBack = { state.screen = Screen.Reader }) }) { pad ->
        LazyColumn(Modifier.padding(pad).fillMaxSize(), contentPadding = PaddingValues(vertical = 8.dp)) {
            item {
                AppUpdateCard(Modifier.padding(horizontal = 18.dp, vertical = 8.dp))
                Text("Download the translations you want to read and compare. Each comes straight from its publisher " +
                    "(eBible.org, or the Hebrew and Greek projects on GitHub) and is set up on your phone, where it " +
                    "works offline. Opening this screen checks GitHub for a newer Claude Translation and a newer version of the app.",
                    Modifier.padding(horizontal = 18.dp, vertical = 8.dp), color = c.muted, fontSize = 14.sp)
                library.error?.let { Text(it, Modifier.padding(horizontal = 18.dp, vertical = 4.dp), color = c.severity[2], fontSize = 14.sp) }
                if (library.networkBlocked) OutlinedButton({
                    context.startActivity(android.content.Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        android.net.Uri.fromParts("package", context.packageName, null)))
                }, Modifier.padding(horizontal = 18.dp, vertical = 4.dp)) { Text("Open app settings") }
            }
            item(key = "study") {
                val p = library.progress[Library.STUDY]
                val have = db.studyVersion
                Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 12.dp)) {
                    Text("STUDY NOTES", color = c.muted, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(Study.NAME, fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
                            Text("2.9 MB from ${Study.HOST} · CC BY-SA 4.0", color = c.muted, fontSize = 13.sp)
                        }
                        Spacer(Modifier.width(12.dp))
                        when {
                            p != null -> Text(if (p >= 1f) "Installing…" else "${(p * 100).toInt()}%", color = c.verseNumber)
                            have == null -> Button({ library.downloadStudy() }) { Text("Download") }
                            have != Study.VERSION -> Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton({ db.removeStudy() }) { Text("Remove") }
                                Button({ library.downloadStudy() }) { Text("Update") }
                            }
                            else -> OutlinedButton({ db.removeStudy() }) { Text("Remove") }
                        }
                    }
                    if (p != null) LinearProgressIndicator({ p }, Modifier.fillMaxWidth().padding(top = 8.dp))
                    Text("A study Bible's notes from Tyndale House: about 17,000 notes on the text, an introduction to " +
                        "every book, and articles on themes and people. Tap a verse and open Study to read the notes on " +
                        "it; a book's introduction and articles are under About the book. They work with every " +
                        "translation.", Modifier.padding(top = 6.dp), fontSize = 14.sp, lineHeight = 20.sp,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.85f))
                }
                HorizontalDivider(Modifier.padding(horizontal = 18.dp), color = c.muted.copy(alpha = 0.15f))
                Text("TRANSLATIONS", Modifier.padding(start = 18.dp, top = 14.dp), color = c.muted, fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold)
            }
            items(entries, key = { it.id }) { e ->
                val have = db.installedVersion(e.id)
                val p = library.progress[e.id]
                Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("${e.name} (${e.code})", fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
                            Text(listOfNotNull(if (e.sizeMb > 0) "%.1f MB from %s".format(e.sizeMb, e.host) else null, e.license)
                                .joinToString(" · "), color = c.muted, fontSize = 13.sp)
                        }
                        Spacer(Modifier.width(12.dp))
                        when {
                            p != null -> Text(if (p >= 1f) "Installing…" else "${(p * 100).toInt()}%", color = c.verseNumber)
                            // Built in, but a different version is published: update it in place. It can't be removed.
                            e.bundled -> library.ctLatest?.takeIf { have != null && it.version != have }
                                ?.let { Button({ library.download(e) }) { Text("Update") } }
                                ?: Text("Built in", color = c.muted, fontSize = 14.sp)
                            have == null -> Button({ library.download(e) }, enabled = e.source != null) { Text("Download") }
                            e.source != null && have != e.version -> Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton({ remove(db, state, e.id) }) { Text("Remove") }
                                Button({ library.download(e) }) { Text("Update") }
                            }
                            else -> OutlinedButton({ remove(db, state, e.id) }) { Text("Remove") }
                        }
                    }
                    if (p != null) LinearProgressIndicator({ p }, Modifier.fillMaxWidth().padding(top = 8.dp))
                    Text(e.description, Modifier.padding(top = 6.dp), fontSize = 14.sp, lineHeight = 20.sp,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.85f))
                }
                HorizontalDivider(Modifier.padding(horizontal = 18.dp), color = c.muted.copy(alpha = 0.15f))
            }
        }
    }
}

private fun remove(db: BibleDb, state: AppState, id: Int) {
    if (Player.active && Player.tid == id) Player.stop()
    if (state.translationId == id) { state.translationId = BibleDb.CORE_ID; state.chapter = 1; state.target = null }
    state.compare = state.compare - id
    state.save()
    db.remove(id)
}
