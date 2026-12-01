package io.github.randomfox.bible

import android.content.Context
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/** One release in a changelog: [key] is the app's version name, or the entry number for a translation. */
data class ChangeEntry(val key: String, val date: String, val title: String, val body: String)
data class ChangeSection(val name: String, val entries: List<ChangeEntry>)

/**
 * The changelogs: the app's own (assets/changelog.md) and the Claude Translation's, which its pack carries
 * (the changelog table, from CHANGELOG.md in its repository). The other translations' publishers don't publish
 * changelogs, so there is nothing to show for them.
 *
 * After the app or the Claude Translation is updated, [pending] holds the entries the reader hasn't seen, and the app
 * shows them once. The versions already seen are kept in the "whatsnew" preferences.
 */
object WhatsNew {
    var pending by mutableStateOf<List<ChangeSection>>(emptyList())
        private set

    private const val APP = "Bible Reader"
    private const val CT = "Claude Translation"

    fun appEntries(context: Context): List<ChangeEntry> =
        context.assets.open("changelog.md").use { it.readBytes().decodeToString() }.split(Regex("(?m)^## ")).drop(1)
            .mapNotNull { part ->
                val head = part.substringBefore('\n').trim().split(" · ")
                if (head.size < 3) null else ChangeEntry(head[0], head[1], head.drop(2).joinToString(" · "),
                    part.substringAfter('\n', "").trim())
            }

    fun ctEntries(db: BibleDb) = db.changelog(BibleDb.CORE_ID)

    /**
     * Run once when the app starts. [ctFromApk] says whether this start installed the Claude Translation bundled in
     * the APK, i.e. the app was just installed or updated and brought a different Claude Translation.
     */
    fun onStart(context: Context, db: BibleDb, ctFromApk: Boolean) {
        val prefs = prefs(context)
        val info = context.packageManager.getPackageInfo(context.packageName, 0)
        val current = info.versionName ?: return
        val seen = prefs.getString("app", null)
        val updated = info.firstInstallTime != info.lastUpdateTime
        val all = appEntries(context)
        val app = when {
            // Versions before 0.10.0 didn't record what was seen: after such an update, show this version's entry.
            seen == null -> if (updated) all.filter { compare(it.key, current) == 0 } else emptyList()
            compare(seen, current) < 0 -> all.filter { compare(it.key, seen) > 0 && compare(it.key, current) <= 0 }
            else -> emptyList()
        }
        prefs.edit().putString("app", current).apply()
        val ct = newCt(context, db, firstShowsNewest = ctFromApk && updated)
        pending = listOfNotNull(app.takeIf { it.isNotEmpty() }?.let { ChangeSection(APP, it) },
            ct.takeIf { it.isNotEmpty() }?.let { ChangeSection(CT, it) })
    }

    /** After the Claude Translation is updated from the Translations screen. */
    fun afterCtUpdate(context: Context, db: BibleDb) {
        val ct = newCt(context, db, firstShowsNewest = true)
        if (ct.isNotEmpty()) pending = pending.filter { it.name != CT } + ChangeSection(CT, ct)
    }

    fun dismiss() { pending = emptyList() }

    /** The Claude Translation's entries newer than the last one seen, and records the newest as seen. */
    private fun newCt(context: Context, db: BibleDb, firstShowsNewest: Boolean): List<ChangeEntry> {
        val entries = ctEntries(db)
        val newest = entries.maxOfOrNull { it.key.toInt() } ?: return emptyList()
        val prefs = prefs(context)
        val seen = prefs.getInt("ct", -1)
        prefs.edit().putInt("ct", newest).apply()
        return when {
            seen == -1 -> if (firstShowsNewest) entries.filter { it.key.toInt() == newest } else emptyList()
            else -> entries.filter { it.key.toInt() > seen }
        }
    }

    private fun prefs(context: Context) = context.getSharedPreferences("whatsnew", Context.MODE_PRIVATE)

    /** Compares version names by their numbers ("0.10.0" > "0.9.1"); anything after a "-" is ignored. */
    fun compare(a: String, b: String): Int {
        fun parts(v: String) = v.substringBefore('-').split('.').map { it.toIntOrNull() ?: 0 }
        val x = parts(a); val y = parts(b)
        for (i in 0 until maxOf(x.size, y.size)) {
            val d = x.getOrElse(i) { 0 } - y.getOrElse(i) { 0 }
            if (d != 0) return d
        }
        return 0
    }

    fun formatDate(iso: String): String = runCatching {
        LocalDate.parse(iso).format(DateTimeFormatter.ofPattern("d MMMM yyyy", Locale.getDefault()))
    }.getOrDefault(iso)
}

@Composable
private fun Entry(e: ChangeEntry, version: Boolean) {
    val c = LocalBibleColors.current
    Text(e.title, Modifier.padding(top = 12.dp), fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
    Text((if (version) "Version ${e.key} · " else "") + WhatsNew.formatDate(e.date), color = c.muted, fontSize = 13.sp)
    Markdown(e.body, Modifier.padding(top = 4.dp), fontSize = 14.sp)
}

@Composable
private fun Section(s: ChangeSection) {
    val c = LocalBibleColors.current
    Text(s.name, Modifier.padding(top = 8.dp), style = MaterialTheme.typography.titleMedium, color = c.verseNumber)
    s.entries.forEach { Entry(it, version = s.name == "Bible Reader") }
}

/** Shown once after an update, over whatever screen is open. */
@Composable
fun WhatsNewDialog() {
    val sections = WhatsNew.pending
    if (sections.isEmpty()) return
    AlertDialog({ WhatsNew.dismiss() },
        confirmButton = { TextButton({ WhatsNew.dismiss() }) { Text("OK") } },
        title = { Text("What's new") },
        text = {
            Column(Modifier.heightIn(max = 520.dp).verticalScroll(rememberScrollState())) {
                sections.forEachIndexed { i, s ->
                    if (i > 0) HorizontalDivider(Modifier.padding(top = 16.dp))
                    Section(s)
                }
            }
        })
}

/** Every change, from About → What's new. */
@Composable
fun ChangelogScreen(db: BibleDb, state: AppState) {
    val context = LocalContext.current
    val sections = remember {
        listOf(ChangeSection("Bible Reader", WhatsNew.appEntries(context)), ChangeSection("Claude Translation", WhatsNew.ctEntries(db)))
            .filter { it.entries.isNotEmpty() }
    }
    Scaffold(topBar = { BlueBar({ Text("What's new") }, onBack = { state.screen = Screen.About }) }) { pad ->
        Column(Modifier.padding(pad).fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 18.dp, vertical = 8.dp)) {
            sections.forEachIndexed { i, s ->
                if (i > 0) HorizontalDivider(Modifier.padding(top = 20.dp))
                Section(s)
            }
            if (WhatsNew.ctEntries(db).isEmpty()) Text("The Claude Translation installed here has no changelog yet. " +
                "Releases after 1 December 2026 carry one.", Modifier.padding(top = 16.dp), fontSize = 14.sp,
                color = LocalBibleColors.current.muted)
            Text("The other translations come straight from their publishers, who don't publish a list of changes.",
                Modifier.padding(top = 16.dp), fontSize = 14.sp, color = LocalBibleColors.current.muted)
            Spacer(Modifier.navigationBarsPadding().height(24.dp))
        }
    }
}
