package io.github.randomfox.bible

import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URI
import java.net.URLDecoder
import java.util.Locale

/**
 * A recording of a whole translation that its publisher offers free, one MP3 per chapter in KJV numbering. The app
 * streams each chapter from the publisher as it plays; nothing is downloaded ahead or rehosted.
 */
sealed class Recording(val code: String, val reader: String, val host: String, val license: String) {
    /** The chapter's MP3. [chapters] is the book's chapter count, to check a publisher's file list against. */
    abstract suspend fun url(book: Int, chapter: Int, chapters: Int): String

    /** The Berean Standard Bible read by Bob Souer, from openbible.com, which publishes it with the BSB's partners. */
    data object BsbSouer : Recording("BSB", "Bob Souer", "openbible.com", "Public domain") {
        private val ABBR = ("Gen Exo Lev Num Deu Jos Jdg Rut 1Sa 2Sa 1Ki 2Ki 1Ch 2Ch Ezr Neh Est Job Psa Pro Ecc Sng Isa " +
            "Jer Lam Ezk Dan Hos Jol Amo Oba Jon Mic Nam Hab Zep Hag Zec Mal Mat Mrk Luk Jhn Act Rom 1Co 2Co Gal Eph " +
            "Php Col 1Th 2Th 1Ti 2Ti Tts Phm Heb Jas 1Pe 2Pe 1Jn 2Jn 3Jn Jud Rev").split(" ")

        override suspend fun url(book: Int, chapter: Int, chapters: Int) =
            "https://openbible.com/audio/souer/BSB_%02d_%s_%03d.mp3".format(book, ABBR[book - 1], chapter)
    }

    /**
     * The World English Bible read by Winfred W. Henson, from eBible.org. Its file names don't follow one pattern, so
     * the book's folder listing gives them: one MP3 per chapter, in chapter order, leaving out the two duplicates
     * named "(1)". If the count doesn't match the book's chapters, the recording isn't played rather than risk the
     * wrong chapter.
     */
    data object WebHenson : Recording("WEB", "Winfred Henson", "ebible.org", "Public domain") {
        private const val BASE = "https://ebible.org/eng-web/audio/"
        private val folders = HashMap<Int, List<String>>()
        private var books: List<String>? = null

        override suspend fun url(book: Int, chapter: Int, chapters: Int): String = withContext(Dispatchers.IO) {
            val dirs = books ?: Regex("""href="(\d\d_[^"/]+/)"""").findAll(get(BASE)).map { it.groupValues[1] }.toList()
                .also { books = it }
            val dir = dirs.firstOrNull { it.startsWith("%02d_".format(book)) } ?: error("This recording has no such book.")
            val files = folders.getOrPut(book) {
                Regex("""href="([^"/]+\.mp3)"""").findAll(get(BASE + dir)).map { it.groupValues[1] }
                    .filter { !URLDecoder.decode(it, "UTF-8").contains("(1)") }.sorted().toList()
            }
            check(files.size == chapters) { "eBible.org's files for this book have changed, so the recording can't be played." }
            BASE + dir + files[chapter - 1]
        }

        private fun get(url: String): String {
            val c = URI(url).toURL().openConnection() as HttpURLConnection
            c.connectTimeout = 15_000; c.readTimeout = 30_000
            try {
                check(c.responseCode == 200) { "Couldn't reach ${URI(url).host}." }
                return c.inputStream.bufferedReader().readText()
            } finally { c.disconnect() }
        }
    }

    companion object {
        val ALL = listOf(BsbSouer, WebHenson)
        fun forCode(code: String) = ALL.firstOrNull { it.code == code }
    }
}

/**
 * Reads the Bible aloud, chapter after chapter: a publisher's [Recording] where the reading translation has one, or
 * the phone's own text-to-speech voice for any English translation. With the phone's voice the verse being read is
 * known, so the reader highlights it and keeps it in view. A [PlaybackService] keeps playing with the screen off and
 * shows the controls in a notification and on the lock screen. State is Compose state, so the player bar and the
 * reader follow it.
 */
object Player {
    var active by mutableStateOf(false)          // a chapter is loaded: the player bar shows
        private set
    var playing by mutableStateOf(false)
        private set
    var loading by mutableStateOf(false)
        private set
    var tid by mutableIntStateOf(0)
        private set
    var book by mutableIntStateOf(0)
        private set
    var chapter by mutableIntStateOf(0)
        private set
    /** The verse being read, with the phone's voice; null with a recording, whose verse timings aren't known. */
    var verseId by mutableStateOf<Long?>(null)
        private set
    /** The chapter's own verse at or before the one being read, for going to it (additions have numbers of their own). */
    var verse by mutableStateOf<Int?>(null)
        private set
    /** The recording playing, or null for the phone's voice. */
    var recording by mutableStateOf<Recording?>(null)
        private set
    var speed by mutableFloatStateOf(1f)
        private set
    var error by mutableStateOf<String?>(null)
        private set

    /** Called on every change, for the notification. */
    var onChange: (() -> Unit)? = null

    private lateinit var app: Context
    private var db: BibleDb? = null
    private var state: AppState? = null
    private val main = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var job: Job? = null
    private var media: MediaPlayer? = null
    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private var verses: List<Verse> = emptyList()
    private var generation = 0  // bumped whenever playback restarts, so callbacks for old utterances are ignored
    private var wake: PowerManager.WakeLock? = null
    private var focus: AudioFocusRequest? = null
    private var resumeOnFocus = false

    private val attributes = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build()

    /** The app's current library and reading state; called whenever the activity creates them. */
    fun attach(context: Context, db: BibleDb, state: AppState) {
        app = context.applicationContext; this.db = db; this.state = state
        PlaybackService.BOOK_NAMES = db.books.map { it.name }
    }

    /** Whether [t] can be read aloud: it has a recording, or it is in English for the phone's voice. */
    fun canRead(t: Translation) = Recording.forCode(t.code) != null || t.language == "en"

    /** Starts reading [t] at [book] [chapter] from [fromVerse], with its recording if it has one and [useRecording]. */
    fun start(t: Translation, book: Int, chapter: Int, fromVerse: Int, useRecording: Boolean = true) {
        stopSound()
        tid = t.id; this.book = book; this.chapter = chapter
        recording = Recording.forCode(t.code).takeIf { useRecording || t.language != "en" }
        active = true; error = null
        ContextCompat.startForegroundService(app, Intent(app, PlaybackService::class.java))
        play(fromVerse)
    }

    fun toggle() = if (playing || loading) pause() else resume()

    fun pause() {
        resumeOnFocus = false
        media?.takeIf { it.isPlaying }?.pause()
        if (recording == null) { generation++; tts?.stop() }
        playing = false; loading = false
        releaseWake(); changed()
    }

    fun resume() {
        if (!active) return
        error = null
        val m = media
        if (recording != null && m != null && !loading) {
            if (requestFocus()) {
                m.start()
                if (speed != 1f) m.playbackParams = m.playbackParams.setSpeed(speed)
                playing = true; acquireWake(); changed()
            }
        } else play(verse ?: 1, verseId)
    }

    /** Stops reading and closes the player bar and notification. */
    fun stop() {
        stopSound()
        active = false; playing = false; loading = false; verse = null; verseId = null; error = null
        abandonFocus()
        app.stopService(Intent(app, PlaybackService::class.java))
        changed()
    }

    fun next() = move(+1)
    fun previous() = move(-1)

    /** Switches between the recording and the phone's voice, from the start of the chapter. */
    fun switchVoice() {
        val t = db?.translation(tid) ?: return
        start(t, book, chapter, 1, useRecording = recording == null)
    }

    fun cycleSpeed() {
        speed = when (speed) { 1f -> 1.25f; 1.25f -> 1.5f; 1.5f -> 0.75f; else -> 1f }
        media?.takeIf { it.isPlaying }?.let { it.playbackParams = it.playbackParams.setSpeed(speed) }
        if (recording == null && playing) play(verse ?: 1, verseId) else changed()
    }

    private fun move(delta: Int) {
        val db = db ?: return
        val pages = db.chapters(tid, state?.apocrypha == true)
        val i = pages.indexOf(ChapterRef(book, chapter))
        val to = pages.getOrNull(i + delta) ?: run { if (delta > 0) stop(); return }
        follow(to)
        book = to.book; chapter = to.chapter
        stopSound()
        play(1)
    }

    /** Moves the reader along with the reading, if it is showing the chapter that just ended. */
    private fun follow(to: ChapterRef) {
        val s = state ?: return
        if (s.translationId == tid && s.book == book && s.chapter == chapter) {
            s.book = to.book; s.chapter = to.chapter; s.save()
        }
    }

    private fun play(fromVerse: Int, fromId: Long? = null) {
        if (!requestFocus()) { error = "Another app is playing sound."; changed(); return }
        acquireWake()
        // The recordings have the 66 books only: Daniel 13-14, Psalm 151 and the Apocrypha are read by the phone's voice.
        val rec = recording?.takeIf { book <= 66 && (book to chapter) !in Apocrypha.EXTRA_CHAPTERS }
        if (rec != null) playRecording(rec) else speak(fromVerse, fromId)
    }

    private fun playRecording(rec: Recording) {
        loading = true; playing = false; verse = null; verseId = null; changed()
        val gen = ++generation
        job = scope.launch {
            val url = try {
                rec.url(book, chapter, db!!.chapters(tid).count { it.book == book })
            } catch (e: Exception) {
                fail(e.message ?: "Couldn't reach ${rec.host}."); return@launch
            }
            if (gen != generation) return@launch
            media = MediaPlayer().apply {
                setAudioAttributes(attributes)
                setWakeMode(app, PowerManager.PARTIAL_WAKE_LOCK)
                setDataSource(url)
                setOnPreparedListener {
                    if (gen != generation) return@setOnPreparedListener
                    if (speed != 1f) it.playbackParams = it.playbackParams.setSpeed(speed)
                    it.start(); loading = false; playing = true; changed()
                }
                setOnCompletionListener { if (gen == generation) next() }
                setOnErrorListener { _, _, _ -> if (gen == generation) fail("Couldn't play the recording from ${rec.host}."); true }
                prepareAsync()
            }
        }
    }

    private fun speak(fromVerse: Int, fromId: Long? = null) {
        val db = db ?: return
        val engine = tts
        if (engine == null || !ttsReady) {
            loading = true; changed()
            if (engine == null) tts = TextToSpeech(app) { status ->
                main.post {
                    ttsReady = status == TextToSpeech.SUCCESS
                    if (!ttsReady) { fail("This phone has no text-to-speech voice."); return@post }
                    tts?.setAudioAttributes(attributes)
                    if (Locale.getDefault().language != "en") tts?.language = Locale.US
                    tts?.setOnUtteranceProgressListener(listener)
                    if (active && loading) speak(fromVerse, fromId)
                }
            }
            return
        }
        verses = db.chapter(tid, book, chapter, state?.apocrypha == true).filter { it.id != 0L }
        if (verses.isEmpty()) { next(); return }
        val start = (if (fromId != null) verses.indexOfFirst { it.id == fromId } else -1).takeIf { it >= 0 }
            ?: verses.indexOfFirst { it.insert == null && it.verse >= fromVerse }.takeIf { it >= 0 } ?: 0
        val gen = ++generation
        engine.setSpeechRate(speed)
        for (i in start..verses.lastIndex) {
            engine.speak(spoken(verses[i].text), if (i == start) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD,
                Bundle(), "$gen:$i:${if (i == verses.lastIndex) "end" else ""}")
        }
        mark(start); loading = false; playing = true; changed()
    }

    private val listener = object : UtteranceProgressListener() {
        override fun onStart(id: String) = main.post { parse(id)?.let { mark(it.first); changed() } }.let { }
        override fun onDone(id: String) = main.post { parse(id)?.let { if (it.second) next() } }.let { }
        @Deprecated("Deprecated in Java")
        override fun onError(id: String) = main.post { if (parse(id) != null) fail("The phone's voice stopped.") }.let { }
        /** (index in the chapter, last in the chapter) for an utterance of the current playback, or null for an old one. */
        private fun parse(id: String): Pair<Int, Boolean>? {
            val p = id.split(":")
            return if (p.size == 3 && p[0].toIntOrNull() == generation && playing) p[1].toInt() to (p[2] == "end") else null
        }
    }

    /** Marks the [i]th verse of the chapter as the one being read. */
    private fun mark(i: Int) {
        val v = verses.getOrNull(i) ?: return
        verseId = v.id
        verse = verses.subList(0, i + 1).lastOrNull { it.insert == null }?.verse ?: 1
    }

    /** A verse as the phone's voice should say it: brackets and paragraph signs left out. */
    private fun spoken(text: String) = text.replace(Regex("""[\[\]¶]"""), "").replace(Regex("""\s+"""), " ").trim()

    private fun fail(message: String) {
        stopSound(); playing = false; loading = false; error = message; releaseWake(); changed()
    }

    private fun stopSound() {
        generation++
        job?.cancel(); job = null
        media?.run { setOnCompletionListener(null); release() }; media = null
        tts?.stop()
        releaseWake()
    }

    private fun changed() { onChange?.invoke() }

    private fun acquireWake() {
        if (wake?.isHeld == true) return
        wake = (app.getSystemService(Context.POWER_SERVICE) as PowerManager)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "BibleReader:listen").apply { acquire(3 * 60 * 60 * 1000L) }
    }

    private fun releaseWake() { wake?.takeIf { it.isHeld }?.release(); wake = null }

    private fun requestFocus(): Boolean {
        val am = app.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val req = focus ?: AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN).setAudioAttributes(attributes)
            .setOnAudioFocusChangeListener { change ->
                when (change) {
                    AudioManager.AUDIOFOCUS_LOSS -> pause()
                    AudioManager.AUDIOFOCUS_LOSS_TRANSIENT, AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK ->
                        if (playing) { pause(); resumeOnFocus = true }
                    AudioManager.AUDIOFOCUS_GAIN -> if (resumeOnFocus) { resumeOnFocus = false; resume() }
                }
            }.build().also { focus = it }
        return am.requestAudioFocus(req) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
    }

    private fun abandonFocus() {
        focus?.let { (app.getSystemService(Context.AUDIO_SERVICE) as AudioManager).abandonAudioFocusRequest(it) }
        focus = null
    }
}
