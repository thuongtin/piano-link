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
    )

    interface Commands {
        fun playPause()
        fun stop()
        fun seekTo(positionUs: Long)
        fun skipNext()
    }

    private val _nowPlaying = MutableStateFlow<NowPlaying?>(null)
    val nowPlaying: StateFlow<NowPlaying?> = _nowPlaying.asStateFlow()

    @Volatile var commands: Commands? = null

    fun publish(value: NowPlaying?) { _nowPlaying.value = value }
}
