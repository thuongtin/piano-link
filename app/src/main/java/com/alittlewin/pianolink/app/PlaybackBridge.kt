package com.alittlewin.pianolink.app

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Process-wide link between the ViewModel that owns playback and [PlaybackService].
 * The service only mirrors [nowPlaying] and forwards notification / media-session buttons.
 */
object PlaybackBridge {
    data class NowPlaying(
        val id: String,
        val title: String,
        val subtitle: String,
        val mode: TransportMode,
        val positionUs: Long,
        val durationUs: Long,
        val speedPermille: Int,
        /** "Thư giãn · 3/42" while a queue plays, else null. */
        val queueLabel: String? = null,
        val hasNext: Boolean = false,
        /** True during the silent pause between two queue pieces while keeping the service awake. */
        val waitingNext: Boolean = false,
    )

    interface Commands {
        fun playPause()
        fun pause()
        fun stop()
        fun seekTo(positionUs: Long)
        fun skipNext()
    }

    private val _nowPlaying = MutableStateFlow<NowPlaying?>(null)
    val nowPlaying: StateFlow<NowPlaying?> = _nowPlaying.asStateFlow()

    @Volatile var commands: Commands? = null
    private var serviceRunning = false

    /** Publishes [value] and returns whether [PlaybackService] is already running in the foreground. */
    @Synchronized
    fun publish(value: NowPlaying?): Boolean {
        _nowPlaying.value = value
        return serviceRunning
    }

    @Synchronized
    fun markServiceRunning(running: Boolean) {
        serviceRunning = running
    }

    /** Atomically marks the service stopped if playback is still idle, so a concurrent start never misses it. */
    @Synchronized
    fun tryStopService(): Boolean {
        val current = _nowPlaying.value
        if (current != null && current.mode != TransportMode.IDLE) return false
        serviceRunning = false
        return true
    }
}
