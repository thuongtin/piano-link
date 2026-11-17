package com.alittlewin.pianolink.learn

/**
 * Beat onsets of a piece (score time, µs) for the click and the count-in, derived from the
 * measure starts: every measure is divided evenly, so tempo changes between measures follow.
 */
class BeatGrid(val us: LongArray, val accent: BooleanArray, val beatsPerBar: Int, val beatUs: Long) {
    val size: Int get() = us.size

    /** Index of the first beat at or after [positionUs]; [size] when none is left. */
    fun firstAtOrAfter(positionUs: Long): Int {
        var lo = 0; var hi = us.size
        while (lo < hi) { val mid = (lo + hi) ushr 1; if (us[mid] < positionUs) lo = mid + 1 else hi = mid }
        return lo
    }

    companion object {
        /** Beats per bar the click uses: 6/8, 9/8 and 12/8 are felt in dotted quarters. */
        fun beatsFor(meter: String?): Int {
            val parts = meter?.split('/')?.mapNotNull { it.trim().toIntOrNull() } ?: emptyList()
            if (parts.size != 2 || parts[0] !in 1..16) return 4
            val (count, unit) = parts
            return if (unit == 8 && count % 3 == 0 && count > 3) count / 3 else count
        }

        /** Null when the piece has no measures (plain MIDI files). */
        fun of(measureUs: LongArray, durationUs: Long, meter: String?): BeatGrid? {
            val bars = measureUs.size
            if (bars == 0 || durationUs <= 0) return null
            val beats = beatsFor(meter)
            val length = LongArray(bars) { (if (it + 1 < bars) measureUs[it + 1] else durationUs) - measureUs[it] }
            val typical = length.filter { it > 0 }.sorted().let { if (it.isEmpty()) return null else it[it.size / 2] }
            val beat = (typical / beats).coerceAtLeast(1)
            val times = ArrayList<Long>(); val strong = ArrayList<Boolean>()
            for (m in 0 until bars) {
                if (length[m] <= 0) continue
                // A short bar (pickup, or the cut bar before a repeat) holds fewer beats of the same length.
                val count = ((length[m] + beat / 2) / beat).toInt().coerceIn(1, beats * 2)
                val pickup = m == 0 && count < beats
                val step = length[m] / count
                for (b in 0 until count) {
                    times.add(measureUs[m] + b * step)
                    strong.add(b == 0 && !pickup)
                }
            }
            return BeatGrid(times.toLongArray(), strong.toBooleanArray(), beats, beat)
        }
    }
}
