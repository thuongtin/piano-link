package com.alittlewin.pianolink.learn

import android.os.SystemClock
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/** Free-running metronome of the app. [beat] is the beat sounding now (1-based), 0 when stopped. */
data class MetronomeState(val running: Boolean = false, val bpm: Int = 80, val beats: Int = 4, val beat: Int = 0)

/**
 * Standalone metronome on this device's speaker. Beat times are absolute (start + n * interval),
 * so the tempo does not drift; a tempo change restarts the bar.
 */
class Metronome(private val click: ClickPlayer) {
    private val _state = MutableStateFlow(MetronomeState())
    val state: StateFlow<MetronomeState> = _state.asStateFlow()
    /** Bumped on every start, stop and tempo change; stale beat callbacks see a different value and end. */
    @Volatile private var run = 0L

    fun toggle() { if (_state.value.running) stop() else start() }

    fun start() {
        val token = ++run
        click.cancel()
        _state.update { it.copy(running = true, beat = 0) }
        schedule(token, SystemClock.uptimeMillis() + 120, 0)
    }

    fun stop() {
        if (!_state.value.running) return
        run++
        click.cancel()
        _state.update { it.copy(running = false, beat = 0) }
    }

    fun setBpm(bpm: Int) {
        val next = bpm.coerceIn(MIN_BPM, MAX_BPM)
        if (next == _state.value.bpm) return
        _state.update { it.copy(bpm = next) }
        if (_state.value.running) start()
    }

    fun setBeats(beats: Int) {
        val next = beats.coerceIn(1, 12)
        if (next == _state.value.beats) return
        _state.update { it.copy(beats = next) }
        if (_state.value.running) start()
    }

    private fun schedule(token: Long, startMillis: Long, n: Long) {
        val s = _state.value
        val at = startMillis + n * 60_000L / s.bpm
        val beat = (n % s.beats).toInt()
        // 6, 9 and 12 beats are counted as groups of three (6/8 and friends): each group starts strong.
        val strong = beat == 0 || (s.beats >= 6 && s.beats % 3 == 0 && beat % 3 == 0)
        click.playAt(accent = strong && s.beats > 1, uptimeMillis = at) {
            if (token != run) return@playAt
            _state.update { it.copy(beat = beat + 1) }
            schedule(token, startMillis, n + 1)
        }
    }

    companion object {
        const val MIN_BPM = 40
        const val MAX_BPM = 208
    }
}
