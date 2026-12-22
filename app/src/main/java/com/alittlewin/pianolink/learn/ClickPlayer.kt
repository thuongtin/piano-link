package com.alittlewin.pianolink.learn

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Handler
import android.os.HandlerThread
import android.os.SystemClock
import android.util.Log

/**
 * Metronome click on this device's speaker (media volume). Nothing is sent to the piano:
 * the FP-30's own metronome is a separate, user-operated control.
 */
class ClickPlayer {
    private val thread = HandlerThread("PianoLinkClick").apply { start() }
    private val handler = Handler(thread.looper)
    private val token = Any()
    private var strong: AudioTrack? = null
    private var weak: AudioTrack? = null
    private var failed = false

    /** Plays one click [delayMillis] from now; [accent] marks the first beat of a bar. */
    fun play(accent: Boolean, delayMillis: Long = 0) {
        handler.postAtTime({ fire(accent) }, token, SystemClock.uptimeMillis() + delayMillis.coerceAtLeast(0))
    }

    /** Plays at an absolute [SystemClock.uptimeMillis] time and then runs [after] on the click thread. */
    fun playAt(accent: Boolean, uptimeMillis: Long, after: () -> Unit) {
        handler.postAtTime({ fire(accent); after() }, token, uptimeMillis)
    }

    /** Drops every click that has not sounded yet. */
    fun cancel() = handler.removeCallbacksAndMessages(token)

    fun release() {
        cancel()
        handler.post {
            strong?.release(); weak?.release(); strong = null; weak = null
            thread.quitSafely()
        }
    }

    private fun fire(accent: Boolean) {
        if (failed) return
        try {
            if (strong == null) { strong = build(true); weak = build(false) }
            val track = (if (accent) strong else weak) ?: return
            if (track.playState == AudioTrack.PLAYSTATE_PLAYING) track.stop()
            track.reloadStaticData()
            track.play()
        } catch (e: RuntimeException) {
            // No audio output must never break playback on the piano.
            failed = true
            Log.w("PianoLinkClick", "click disabled: ${e.javaClass.simpleName}")
        }
    }

    /** A short decaying sine: clear on small speakers, soft enough next to the piano. */
    private fun build(accent: Boolean): AudioTrack {
        val pcm = LocalClick.samples(accent)
        val frames = pcm.size
        val track = AudioTrack.Builder()
            .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
            .setAudioFormat(AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT).setSampleRate(LocalClick.RATE)
                .setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
            .setTransferMode(AudioTrack.MODE_STATIC)
            .setBufferSizeInBytes(frames * 2)
            .setPerformanceMode(AudioTrack.PERFORMANCE_MODE_LOW_LATENCY)
            .build()
        track.write(pcm, 0, frames)
        return track
    }

}
