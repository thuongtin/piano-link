package com.alittlewin.pianolink.app

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.drawable.Icon
import android.media.MediaMetadata
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.IBinder
import android.os.PowerManager
import android.util.Log
import com.alittlewin.pianolink.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Keeps playback alive while the app is in the background: a mediaPlayback foreground
 * service with a media notification, a MediaSession for lock-screen controls and a partial
 * wake lock while notes are being sent (the MIDI scheduler uses uptime, which stops in deep sleep).
 * It owns no playback state; it stops itself as soon as playback is idle.
 */
class PlaybackService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var session: MediaSession
    private lateinit var wakeLock: PowerManager.WakeLock
    private lateinit var notifications: NotificationManager
    private var shownKey: Any? = null
    private var metadataId: String? = null
    private var lastState: PlaybackBridge.NowPlaying? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        notifications = getSystemService(NotificationManager::class.java)
        notifications.createNotificationChannel(
            NotificationChannel(CHANNEL, "Đang phát trên đàn", NotificationManager.IMPORTANCE_LOW).apply {
                description = "Điều khiển bài đang phát trên FP-30 khi app ở nền"
                setShowBadge(false)
            }
        )
        wakeLock = getSystemService(PowerManager::class.java)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "PianoLink:playback")
            .apply { setReferenceCounted(false) }
        session = MediaSession(this, "PianoLink").apply {
            setSessionActivity(openAppIntent())
            setCallback(object : MediaSession.Callback() {
                override fun onPlay() { if (mode() != TransportMode.PLAYING) PlaybackBridge.commands?.playPause() }
                override fun onPause() { if (mode() == TransportMode.PLAYING) PlaybackBridge.commands?.playPause() }
                override fun onStop() { PlaybackBridge.commands?.stop() }
                override fun onSeekTo(pos: Long) { PlaybackBridge.commands?.seekTo(pos * 1000) }
                override fun onSkipToNext() { PlaybackBridge.commands?.skipNext() }
                override fun onCustomAction(action: String, extras: android.os.Bundle?) {
                    if (action == ACTION_STOP) PlaybackBridge.commands?.stop()
                }
            })
            isActive = true
        }
        scope.launch { PlaybackBridge.nowPlaying.collect(::render) }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_TOGGLE -> PlaybackBridge.commands?.playPause()
            ACTION_STOP -> PlaybackBridge.commands?.stop()
            ACTION_NEXT -> PlaybackBridge.commands?.skipNext()
        }
        // startForegroundService() must always be answered with startForeground(), even if we stop right after.
        val now = PlaybackBridge.nowPlaying.value
        runCatching {
            startForeground(NOTIFICATION_ID, buildNotification(now), ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
            shownKey = now?.let(::notificationKey)
            PlaybackBridge.markServiceRunning(true)
        }.onFailure {
            PlaybackBridge.markServiceRunning(false)
            Log.w(TAG, "startForeground failed: ${it.javaClass.simpleName}")
        }
        if (now == null || now.mode == TransportMode.IDLE) {
            if (PlaybackBridge.tryStopService()) shutdown()
        }
        return START_NOT_STICKY
    }

    /** Swiping the app away from Recents stops the piece (Note Off + pedal release) instead of leaving it orphaned. */
    override fun onTaskRemoved(rootIntent: Intent?) {
        PlaybackBridge.commands?.stop()
        PlaybackBridge.markServiceRunning(false)
        shutdown()
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        PlaybackBridge.markServiceRunning(false)
        scope.cancel()
        if (wakeLock.isHeld) wakeLock.release()
        session.isActive = false
        session.release()
        super.onDestroy()
    }

    private fun mode() = PlaybackBridge.nowPlaying.value?.mode ?: TransportMode.IDLE

    private fun render(now: PlaybackBridge.NowPlaying?) {
        if (now == null || now.mode == TransportMode.IDLE) {
            if (PlaybackBridge.tryStopService()) shutdown()
            return
        }
        if (now.mode == TransportMode.PLAYING) {
            val remainingMs = (now.durationUs - now.positionUs).coerceAtLeast(0) / 1000 * 1000 / now.speedPermille.coerceAtLeast(1)
            wakeLock.acquire((remainingMs + WAKE_MARGIN_MS).coerceAtMost(WAKE_MAX_MS))
        } else if (now.waitingNext) {
            wakeLock.acquire(WAKE_MARGIN_MS)
        } else if (wakeLock.isHeld) {
            wakeLock.release()
        }
        if (metadataId != now.id) {
            metadataId = now.id
            session.setMetadata(MediaMetadata.Builder()
                .putString(MediaMetadata.METADATA_KEY_TITLE, now.title)
                .putString(MediaMetadata.METADATA_KEY_ARTIST, now.subtitle)
                .putLong(MediaMetadata.METADATA_KEY_DURATION, now.durationUs / 1000)
                .build())
        }
        if (stateChanged(lastState, now)) {
            session.setPlaybackState(PlaybackState.Builder()
                .setActions(PlaybackState.ACTION_PLAY or PlaybackState.ACTION_PAUSE or PlaybackState.ACTION_PLAY_PAUSE or
                    PlaybackState.ACTION_STOP or PlaybackState.ACTION_SEEK_TO or
                    (if (now.hasNext) PlaybackState.ACTION_SKIP_TO_NEXT else 0L))
                .addCustomAction(PlaybackState.CustomAction.Builder(ACTION_STOP, "Dừng", R.drawable.ic_stat_stop).build())
                .setState(
                    if (now.mode == TransportMode.PLAYING) PlaybackState.STATE_PLAYING else PlaybackState.STATE_PAUSED,
                    now.positionUs / 1000,
                    if (now.mode == TransportMode.PLAYING) now.speedPermille / 1000f else 0f,
                )
                .build())
        }
        lastState = now
        val key = notificationKey(now)
        if (key != shownKey) {
            shownKey = key
            notifications.notify(NOTIFICATION_ID, buildNotification(now))
        }
    }

    /** Only push a new PlaybackState on mode/speed changes or seeks; the system extrapolates the rest. */
    private fun stateChanged(old: PlaybackBridge.NowPlaying?, now: PlaybackBridge.NowPlaying): Boolean {
        if (old == null || old.id != now.id || old.mode != now.mode || old.speedPermille != now.speedPermille || old.hasNext != now.hasNext) return true
        val drift = now.positionUs - old.positionUs
        return drift < 0 || drift > SEEK_JUMP_US
    }

    private fun notificationKey(now: PlaybackBridge.NowPlaying) = listOf(now.id, now.mode, now.queueLabel, now.hasNext, now.waitingNext)

    private fun buildNotification(now: PlaybackBridge.NowPlaying?): Notification {
        val playing = now?.mode == TransportMode.PLAYING
        val waiting = now?.waitingNext == true
        val toggle = Notification.Action.Builder(
            Icon.createWithResource(this, if (playing) R.drawable.ic_stat_pause else R.drawable.ic_stat_play),
            if (playing) "Tạm dừng" else "Phát",
            serviceIntent(ACTION_TOGGLE, 1),
        ).build()
        val stop = Notification.Action.Builder(Icon.createWithResource(this, R.drawable.ic_stat_stop), "Dừng", serviceIntent(ACTION_STOP, 2)).build()
        val next = if (now?.hasNext == true)
            Notification.Action.Builder(Icon.createWithResource(this, R.drawable.ic_stat_next), "Bài tiếp", serviceIntent(ACTION_NEXT, 3)).build()
        else null
        val state = when {
            now == null -> "Đang dừng"
            waiting -> "Chờ bài tiếp"
            playing -> "Đang phát trên FP-30"
            else -> "Đã tạm dừng"
        }
        return Notification.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_music)
            .setContentTitle(now?.title ?: "Piano Link")
            .setContentText(now?.queueLabel?.let { "$state · $it" } ?: state)
            .setSubText(now?.subtitle?.takeIf { it.isNotBlank() })
            .setContentIntent(openAppIntent())
            .setOngoing(playing || waiting)
            .setShowWhen(false)
            .setCategory(Notification.CATEGORY_TRANSPORT)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .addAction(toggle)
            .addAction(stop)
            .apply { if (next != null) addAction(next) }
            .setStyle(Notification.MediaStyle().setMediaSession(session.sessionToken)
                .apply { if (next != null) setShowActionsInCompactView(0, 1, 2) else setShowActionsInCompactView(0, 1) })
            .build()
    }

    private fun shutdown() {
        if (wakeLock.isHeld) wakeLock.release()
        session.setPlaybackState(PlaybackState.Builder().setState(PlaybackState.STATE_STOPPED, 0, 0f).build())
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun serviceIntent(action: String, code: Int): PendingIntent =
        PendingIntent.getService(this, code, Intent(this, PlaybackService::class.java).setAction(action),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

    /** Same intent as the launcher icon, so the existing task is brought forward instead of a second activity. */
    private fun openAppIntent(): PendingIntent {
        val launch = packageManager.getLaunchIntentForPackage(packageName)!!
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
        return PendingIntent.getActivity(this, 0, launch, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    }

    companion object {
        private const val TAG = "PianoLinkService"
        private const val CHANNEL = "playback"
        private const val NOTIFICATION_ID = 7
        const val ACTION_TOGGLE = "com.alittlewin.pianolink.TOGGLE"
        const val ACTION_STOP = "com.alittlewin.pianolink.STOP"
        const val ACTION_NEXT = "com.alittlewin.pianolink.NEXT"
        private const val WAKE_MARGIN_MS = 2 * 60_000L
        private const val WAKE_MAX_MS = 3 * 60 * 60_000L
        private const val SEEK_JUMP_US = 1_500_000L
    }
}
