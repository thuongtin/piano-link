package com.alittlewin.pianolink.learn

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.util.Log
import java.util.concurrent.Executors
import java.util.concurrent.locks.LockSupport
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

data class RhythmSettings(val bpm: Int = 80, val beats: Int = 4, val piano: Float = 0.8f, val click: Float = 0.65f)

data class RhythmBeat(val index: Int = 0, val total: Int = 0)

enum class RhythmStatus { OFF, STARTING, PLAYING, FOCUS, DISCONNECTED, AUDIO_ERROR }

/** Foreground-only local PCM. This class has no BLE or playback transport dependency. */
class RhythmPractice(context: Context) {
    private class Session {
        val input = RhythmInput()
        lateinit var focus: AudioFocusRequest
    }

    private val audio = context.getSystemService(AudioManager::class.java)
    private val main = Handler(Looper.getMainLooper())
    private val renderThread = Executors.newSingleThreadExecutor { Thread(it, "PianoLinkRhythm") }
    private val attrs = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build()
    private val gate = RhythmGate()
    private var active: Session? = null
    private var released = false
    private val _status = MutableStateFlow(RhythmStatus.OFF)
    val status = _status.asStateFlow()
    private val _beat = MutableStateFlow(RhythmBeat())
    val beat = _beat.asStateFlow()
    private val _settings = MutableStateFlow(RhythmSettings())
    val settings = _settings.asStateFlow()

    /** Saved settings from the last session, clamped like user input. */
    fun restore(saved: RhythmSettings) {
        setBpm(saved.bpm); setBeats(saved.beats); setPiano(saved.piano); setClick(saved.click)
    }

    fun setBpm(value: Int) = _settings.update { it.copy(bpm = value.coerceIn(Metronome.MIN_BPM, Metronome.MAX_BPM)) }
    fun setBeats(value: Int) = _settings.update { it.copy(beats = value.coerceIn(1, 6)) }
    fun setPiano(value: Float) = _settings.update { it.copy(piano = value.coerceIn(0f, 1f)) }
    fun setClick(value: Float) = _settings.update { it.copy(click = value.coerceIn(0f, 1f)) }

    @Synchronized fun start() {
        if (released || active != null) return
        val session = Session()
        session.focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
            .setAudioAttributes(attrs).setWillPauseWhenDucked(true)
            .setOnAudioFocusChangeListener({ change ->
                if (change < 0) finish(session, RhythmStatus.FOCUS)
            }, main).build()
        val granted = runCatching { audio.requestAudioFocus(session.focus) }.getOrNull()
        if (granted != AudioManager.AUDIOFOCUS_REQUEST_GRANTED) {
            _status.value = RhythmStatus.FOCUS
            return
        }
        active = session
        _status.value = RhythmStatus.STARTING
        renderThread.execute { render(session) }
    }

    @Synchronized fun stop(reason: RhythmStatus = RhythmStatus.OFF) {
        val session = active
        if (session != null) finish(session, reason)
        else if (reason == RhythmStatus.OFF) _status.value = reason
    }

    @Synchronized private fun finish(session: Session, reason: RhythmStatus) {
        if (active !== session) return
        session.input.close()
        active = null
        _status.value = reason
        _beat.value = RhythmBeat()
        runCatching { audio.abandonAudioFocusRequest(session.focus) }
    }

    @Synchronized private fun markPlaying(session: Session) {
        if (active === session) _status.value = RhythmStatus.PLAYING
    }

    @Synchronized private fun publishBeat(session: Session, beat: RhythmBeat) {
        if (active === session) _beat.value = beat
    }

    @Synchronized fun setMidiReady(ready: Boolean) {
        if (gate.updateMidiReady(ready)) stop(RhythmStatus.DISCONNECTED)
    }

    @Synchronized fun midi(status: Int, key: Int, value: Int) {
        if (!gate.acceptsMidi()) return
        val session = active ?: return
        if (!session.input.offer(status, key, value)) finish(session, RhythmStatus.AUDIO_ERROR)
    }

    @Synchronized fun release() {
        released = true
        stop()
        renderThread.shutdown()
    }

    private fun render(session: Session) {
        val input = session.input
        if (input.isClosed) return
        var track: AudioTrack? = null
        val rate = runCatching { audio.getProperty(AudioManager.PROPERTY_OUTPUT_SAMPLE_RATE) }.getOrNull()?.toIntOrNull()
            ?.takeIf { it in 44_100..96_000 } ?: RhythmMixer.RATE
        val blockSize = rate / 200
        val mixer = RhythmMixer(rate)
        data class PendingBeat(val frame: Long, val beat: RhythmBeat)
        try {
            Process.setThreadPriority(Process.THREAD_PRIORITY_AUDIO)
            val burst = audio.getProperty(AudioManager.PROPERTY_OUTPUT_FRAMES_PER_BUFFER)?.toIntOrNull()
                ?.takeIf { it in 1..4096 } ?: blockSize
            val minimum = AudioTrack.getMinBufferSize(rate,
                AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT)
            check(minimum > 0)
            val output = AudioTrack.Builder().setAudioAttributes(attrs).setAudioFormat(
                AudioFormat.Builder().setSampleRate(rate)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT).build()
            ).setTransferMode(AudioTrack.MODE_STREAM)
                .setBufferSizeInBytes(maxOf(2 * minimum, 12 * maxOf(burst, blockSize) * 2))
                .setPerformanceMode(AudioTrack.PERFORMANCE_MODE_LOW_LATENCY).build()
            track = output
            check(output.state == AudioTrack.STATE_INITIALIZED)
            val burstBudget = maxOf(burst, blockSize)
            val requested = 3 * burstBudget
            if (output.bufferSizeInFrames > requested) output.setBufferSizeInFrames(requested)
            if (output.startThresholdInFrames > output.bufferSizeInFrames) {
                output.setStartThresholdInFrames(output.bufferSizeInFrames.coerceAtLeast(1))
            }
            val block = ShortArray(blockSize)
            // Warm up through silence; start the first click only after filling the startup threshold.
            val preroll = output.startThresholdInFrames
            var remaining = preroll
            while (remaining > 0 && !input.isClosed) {
                val count = output.write(block, 0, minOf(block.size, remaining), AudioTrack.WRITE_NON_BLOCKING)
                check(count > 0)
                remaining -= count
            }
            if (input.isClosed) return
            output.play()
            markPlaying(session)
            var offset = block.size
            var stalled = 0
            var lastBeatFrame = -1L
            val pending = ArrayDeque<PendingBeat>(4)
            var underruns = output.underrunCount
            var nextBufferCheck = rate.toLong()
            while (!input.isClosed) {
                if (offset == block.size) {
                    val head = output.playbackHeadPosition.toLong() and 0xffff_ffffL
                    while (pending.firstOrNull()?.let { it.frame <= head } == true) {
                        publishBeat(session, pending.removeFirst().beat)
                    }
                    if (head >= nextBufferCheck) {
                        val count = output.underrunCount
                        val currentSize = output.bufferSizeInFrames
                        val target = minOf(currentSize + burstBudget, 6 * burstBudget, output.bufferCapacityInFrames)
                        if (count > underruns && target > currentSize) output.setBufferSizeInFrames(target)
                        underruns = count
                        nextBufferCheck = head + rate
                    }
                    input.drain(mixer)
                    val s = _settings.value
                    mixer.configure(s.bpm, s.beats, s.piano, s.click)
                    mixer.render(block)
                    if (mixer.lastBeatFrame() != lastBeatFrame) {
                        lastBeatFrame = mixer.lastBeatFrame()
                        pending.addLast(PendingBeat(preroll + lastBeatFrame, RhythmBeat(mixer.lastBeat(), s.beats)))
                    }
                    offset = 0
                }
                if (input.isClosed) break
                val written = output.write(block, offset, block.size - offset, AudioTrack.WRITE_NON_BLOCKING)
                check(written >= 0)
                if (written == 0) {
                    check(++stalled < 1000)
                    LockSupport.parkNanos(1_000_000)
                } else {
                    stalled = 0
                    offset += written
                }
            }
        } catch (e: RuntimeException) {
            Log.w(TAG, "Local audio stopped: ${e.javaClass.simpleName}")
            finish(session, RhythmStatus.AUDIO_ERROR)
        } finally {
            mixer.clearNotes()
            track?.let {
                runCatching { it.pause(); it.flush() }
                runCatching { Log.d(TAG, "sampleRate=${it.sampleRate} bufferFrames=${it.bufferSizeInFrames} underruns=${it.underrunCount}") }
                it.release()
            }
        }
    }

    private companion object {
        const val TAG = "PianoLinkRhythm"
    }
}
