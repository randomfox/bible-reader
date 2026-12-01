package io.github.randomfox.bible

import android.app.Activity
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.IntentCompat
import androidx.core.content.pm.PackageInfoCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/** What app.json, published with each app release by scripts/release.sh, says about the latest release. */
data class AppRelease(val version: String, val code: Long, val size: Long, val sha256: String, val url: String, val page: String)

/**
 * Updates the app itself from this repository's GitHub releases. [check] fetches app.json from the latest release (a
 * few hundred bytes). [install] downloads the APK it names, checks its size, SHA-256, package and version, and hands it
 * to Android's package installer, which asks the user to confirm and only accepts an APK signed with the same key as
 * the installed app. Nothing runs in the background: the check happens on the Translations screen, which already
 * asks GitHub about the Claude Translation, and when the user taps Check for updates on the About screen.
 */
object Updater {
    /** https://github.com/randomfox/bible-reader/releases/ unless a test build points it elsewhere (see build.gradle.kts). */
    private const val BASE = BuildConfig.UPDATE_BASE
    private const val LATEST = "${BASE}latest/download/app.json"
    /** APKs are only downloaded from this repository's releases, whatever app.json says. */
    private const val DOWNLOADS = "${BASE}download/"
    private const val ACTION_STATUS = "io.github.randomfox.bible.UPDATE_STATUS"

    private lateinit var app: Context
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    var latest by mutableStateOf<AppRelease?>(null)
        private set
    /** "checking", "latest" (nothing newer) or null; for the About screen's button. */
    var status by mutableStateOf<String?>(null)
        private set
    /** 0..1 while downloading, 1 while Android installs it, null when idle. */
    var progress by mutableStateOf<Float?>(null)
        private set
    var error by mutableStateOf<String?>(null)
        private set
    /** Set when Android needs the user to allow this app to install apps before it can update itself. */
    var needsPermission by mutableStateOf(false)
        private set

    fun init(context: Context) {
        if (::app.isInitialized) return
        app = context.applicationContext
        // Some phones restart the app when the user allows it to install apps, which loses the update in progress.
        // install() notes the time when it sends the user to that setting; if the app starts again soon after with
        // the permission granted, the update carries on.
        val asked = prefs.getLong(PENDING, 0)
        if (asked != 0L) {
            prefs.edit().remove(PENDING).apply()
            if (System.currentTimeMillis() - asked < 10 * 60_000 && canInstall()) scope.launch { check(); install() }
        }
    }

    private const val PENDING = "update_permission_asked"
    private val prefs get() = app.getSharedPreferences("updater", Context.MODE_PRIVATE)
    private fun canInstall() = Build.VERSION.SDK_INT < 26 || app.packageManager.canRequestPackageInstalls()

    val installedName: String get() = app.packageManager.getPackageInfo(app.packageName, 0).versionName ?: ""
    private val installedCode get() = PackageInfoCompat.getLongVersionCode(app.packageManager.getPackageInfo(app.packageName, 0))

    /** The latest release, if it is newer than this app. */
    val available get() = latest?.takeIf { it.code > installedCode }

    suspend fun check(manual: Boolean = false) = withContext(Dispatchers.IO) {
        if (manual) { status = "checking"; error = null }
        try {
            val o = JSONObject(open(LATEST).inputStream.use { it.readBytes().decodeToString() })
            latest = AppRelease(o.getString("version"), o.getLong("version_code"), o.getLong("size"), o.getString("sha256"),
                o.getString("url"), o.optString("page")).takeIf { it.url.startsWith(DOWNLOADS) }
            if (manual) status = if (available == null) "latest" else null
        } catch (_: Exception) {
            // Offline, or no release with app.json yet. Only a check the user asked for says so.
            if (manual) { status = null; error = "Couldn't reach GitHub to check for updates. Check your connection." }
        }
    }

    fun install() {
        val r = available ?: return
        if (progress != null) return
        error = null
        if (!canInstall()) { needsPermission = true; return }
        needsPermission = false
        prefs.edit().remove(PENDING).apply()
        progress = 0f
        scope.launch {
            val apk = File(app.cacheDir, "update.apk")
            try {
                download(r, apk)
                val info = app.packageManager.getPackageArchiveInfo(apk.path, 0)
                check(info != null && info.packageName == app.packageName && PackageInfoCompat.getLongVersionCode(info) == r.code) {
                    "The downloaded file isn't Bible Reader ${r.version}."
                }
                progress = 1f
                commit(apk)
            } catch (ex: Exception) {
                progress = null
                error = (ex as? IllegalStateException)?.message
                    ?: "The update couldn't be downloaded. Check your connection and try again."
            } finally {
                apk.delete()
            }
        }
    }

    /** Opens Android's "Install unknown apps" setting for this app. */
    fun openPermission(activity: Activity) {
        prefs.edit().putLong(PENDING, System.currentTimeMillis()).apply()
        activity.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${app.packageName}")))
    }

    /** Back from the setting: carry on if the user allowed it. */
    fun resume() {
        if (needsPermission && canInstall()) install()
    }

    fun dismissPermission() { needsPermission = false; prefs.edit().remove(PENDING).apply() }

    /** MainActivity passes on the package installer's reports; returns false for any other intent. */
    fun onIntent(activity: Activity, intent: Intent?): Boolean {
        if (intent?.action != ACTION_STATUS) return false
        when (intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
            PackageInstaller.STATUS_PENDING_USER_ACTION ->
                IntentCompat.getParcelableExtra(intent, Intent.EXTRA_INTENT, Intent::class.java)
                    ?.let { activity.startActivity(it) }
            PackageInstaller.STATUS_SUCCESS -> progress = null  // Android closes the app; it opens on the new version
            PackageInstaller.STATUS_FAILURE_ABORTED -> { progress = null; error = "The update was cancelled." }
            else -> {
                progress = null
                error = "Android didn't install the update" +
                    (intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE)?.let { ": $it" } ?: ".")
            }
        }
        return true
    }

    private fun download(r: AppRelease, to: File) {
        val sha = MessageDigest.getInstance("SHA-256")
        val conn = open(r.url)
        conn.inputStream.use { input ->
            to.outputStream().use { out ->
                val buf = ByteArray(1 shl 16)
                var done = 0L
                while (true) {
                    val n = input.read(buf)
                    if (n < 0) break
                    out.write(buf, 0, n); sha.update(buf, 0, n); done += n
                    progress = (done.toFloat() / r.size).coerceAtMost(0.99f)
                }
            }
        }
        check(to.length() == r.size && sha.digest().joinToString("") { "%02x".format(it) } == r.sha256) {
            "The download was damaged. Try again."
        }
    }

    private fun commit(apk: File) {
        val installer = app.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            setAppPackageName(app.packageName)
            setSize(apk.length())
            if (Build.VERSION.SDK_INT >= 31) setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
        }
        val id = installer.createSession(params)
        installer.openSession(id).use { session ->
            session.openWrite("base.apk", 0, apk.length()).use { out ->
                apk.inputStream().use { it.copyTo(out, 1 shl 16) }
                session.fsync(out)
            }
            val status = Intent(app, MainActivity::class.java).setAction(ACTION_STATUS)
            val flags = PendingIntent.FLAG_UPDATE_CURRENT or (if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0)
            session.commit(PendingIntent.getActivity(app, id, status, flags).intentSender)
        }
    }

    private fun open(url: String) = (URL(url).openConnection() as HttpURLConnection).apply {
        connectTimeout = 15_000; readTimeout = 30_000; instanceFollowRedirects = true
        check(responseCode == 200) { "${URL(url).host} returned $responseCode." }
    }
}

/** The offer of a newer version, with its progress and errors; shown on the Translations and About screens. */
@Composable
fun AppUpdateCard(modifier: Modifier = Modifier) {
    val r = Updater.available ?: return
    val c = LocalBibleColors.current
    val context = LocalContext.current
    val p = Updater.progress
    Surface(modifier.fillMaxWidth(), shape = RoundedCornerShape(10.dp), color = c.tile) {
        Column(Modifier.padding(14.dp)) {
            Text("Bible Reader ${r.version} is available", fontWeight = FontWeight.SemiBold, fontSize = 16.sp, color = c.onTile)
            Text("You have ${Updater.installedName}. The update is %.1f MB from GitHub. Android will ask you to confirm it, and your translations and notes are kept."
                .format(r.size / 1_000_000.0), Modifier.padding(top = 4.dp), fontSize = 14.sp, lineHeight = 20.sp, color = c.onTile)
            if (Updater.needsPermission) {
                Text("First, allow Bible Reader to install apps. Android asks this once, for updates only. Then come back here.",
                    Modifier.padding(top = 8.dp), fontSize = 14.sp, lineHeight = 20.sp, color = c.onTile)
                Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button({ (context as? Activity)?.let { Updater.openPermission(it) } }) { Text("Open setting") }
                    OutlinedButton({ Updater.dismissPermission() }) { Text("Not now") }
                }
            } else if (p != null) {
                Text(if (p >= 1f) "Installing…" else "Downloading… ${(p * 100).toInt()}%", Modifier.padding(top = 8.dp),
                    fontSize = 14.sp, color = c.onTile)
                LinearProgressIndicator({ p }, Modifier.fillMaxWidth().padding(top = 6.dp))
            } else Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button({ Updater.install() }) { Text("Update") }
                if (r.page.isNotEmpty()) TextButton({
                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(r.page)))
                }) { Text("What's new") }
            }
            Updater.error?.let { Text(it, Modifier.padding(top = 6.dp), fontSize = 14.sp, color = c.severity[2]) }
        }
    }
}
