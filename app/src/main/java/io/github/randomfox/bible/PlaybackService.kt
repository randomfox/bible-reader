package io.github.randomfox.bible

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.graphics.drawable.Icon
import android.media.AudioManager
import android.media.MediaMetadata
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.Build
import android.os.IBinder
import androidx.core.content.ContextCompat

/**
 * Keeps [Player] reading with the screen off: a foreground service with a media notification (play/pause, previous
 * and next chapter, stop) and a media session for the lock screen, headphones and Bluetooth buttons. Pauses when
 * headphones are unplugged.
 */
class PlaybackService : Service() {
    private lateinit var session: MediaSession
    private val noisy = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) { Player.pause() }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CHANNEL, "Listening", NotificationManager.IMPORTANCE_LOW)
            .apply { description = "Controls while the Bible is read aloud" })
        session = MediaSession(this, "BibleReader").apply {
            setCallback(object : MediaSession.Callback() {
                override fun onPlay() = Player.resume()
                override fun onPause() = Player.pause()
                override fun onStop() = Player.stop()
                override fun onSkipToNext() = Player.next()
                override fun onSkipToPrevious() = Player.previous()
            })
            isActive = true
        }
        ContextCompat.registerReceiver(this, noisy, IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY),
            ContextCompat.RECEIVER_NOT_EXPORTED)
        Player.onChange = { update() }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            TOGGLE -> Player.toggle()
            NEXT -> Player.next()
            PREVIOUS -> Player.previous()
            STOP -> Player.stop()
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q)
            startForeground(ID, notification(), ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
        else startForeground(ID, notification())
        if (!Player.active) stopSelf()
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        Player.onChange = null
        unregisterReceiver(noisy)
        session.release()
        super.onDestroy()
    }

    private fun update() {
        if (!Player.active) return
        val actions = PlaybackState.ACTION_PLAY or PlaybackState.ACTION_PAUSE or PlaybackState.ACTION_PLAY_PAUSE or
            PlaybackState.ACTION_STOP or PlaybackState.ACTION_SKIP_TO_NEXT or PlaybackState.ACTION_SKIP_TO_PREVIOUS
        session.setPlaybackState(PlaybackState.Builder().setActions(actions)
            .setState(if (Player.playing) PlaybackState.STATE_PLAYING else PlaybackState.STATE_PAUSED,
                PlaybackState.PLAYBACK_POSITION_UNKNOWN, Player.speed).build())
        session.setMetadata(MediaMetadata.Builder()
            .putString(MediaMetadata.METADATA_KEY_TITLE, title())
            .putString(MediaMetadata.METADATA_KEY_ARTIST, subtitle()).build())
        getSystemService(NotificationManager::class.java).notify(ID, notification())
    }

    private fun title() = "${BOOK_NAMES.getOrNull(Player.book - 1) ?: ""} ${Player.chapter}".trim()

    private fun subtitle() = Player.error ?: Player.recording?.let { "${it.reader} · ${it.code}" } ?: "Phone voice"

    private fun notification(): Notification {
        fun action(icon: Int, label: String, what: String) = Notification.Action.Builder(
            Icon.createWithResource(this, icon), label,
            PendingIntent.getService(this, what.hashCode(), Intent(this, PlaybackService::class.java).setAction(what),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)).build()
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP), PendingIntent.FLAG_IMMUTABLE)
        return Notification.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_listen)
            .setContentTitle(title())
            .setContentText(subtitle())
            .setContentIntent(open)
            .setOngoing(Player.playing)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .addAction(action(android.R.drawable.ic_media_previous, "Previous chapter", PREVIOUS))
            .addAction(if (Player.playing || Player.loading) action(android.R.drawable.ic_media_pause, "Pause", TOGGLE)
                else action(android.R.drawable.ic_media_play, "Play", TOGGLE))
            .addAction(action(android.R.drawable.ic_media_next, "Next chapter", NEXT))
            .addAction(action(android.R.drawable.ic_menu_close_clear_cancel, "Stop", STOP))
            .setStyle(Notification.MediaStyle().setMediaSession(session.sessionToken).setShowActionsInCompactView(0, 1, 2))
            .build()
    }

    companion object {
        private const val CHANNEL = "listening"
        private const val ID = 1
        private const val TOGGLE = "toggle"
        private const val NEXT = "next"
        private const val PREVIOUS = "previous"
        private const val STOP = "stop"
        /** Book names for the notification, which may outlive the activity and its library. */
        var BOOK_NAMES: List<String> = emptyList()
    }
}
