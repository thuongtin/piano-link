package com.alittlewin.pianolink.app

import com.alittlewin.pianolink.score.Performance
import com.alittlewin.pianolink.score.PlnFile

const val HAND_RIGHT = 0
const val HAND_LEFT = 1
const val HAND_UNKNOWN = 2

/**
 * Display timeline: what is lit on the sheet, the keyboard and the piano roll at a
 * score position. Scores use the notated durations from PLN (tie continuations
 * included); MIDI files use the real note on/off pairs.
 */
class NoteTimeline(
    val onUs: LongArray,
    val endUs: LongArray,
    val pitch: ByteArray,
    val hand: ByteArray,
    /** Index into [ids], or -1 when the note has no notation (MIDI files). */
    val idIndex: IntArray,
    val ids: List<String>,
    val measureUs: LongArray,
    val measureIdIndex: IntArray,
    val measureNumber: IntArray,
) {
    val size: Int get() = onUs.size
    private val maxSpanUs: Long = (0 until size).maxOfOrNull { endUs[it] - onUs[it] } ?: 0
    val lowestPitch: Int = if (size == 0) 21 else pitch.minOf { it.toInt() }
    val highestPitch: Int = if (size == 0) 108 else pitch.maxOf { it.toInt() }

    /** First index whose onset is strictly after [us]. */
    fun upperBound(us: Long): Int {
        var lo = 0; var hi = size
        while (lo < hi) { val mid = (lo + hi) ushr 1; if (onUs[mid] <= us) lo = mid + 1 else hi = mid }
        return lo
    }

    /** Indices of notes sounding at [us] (onset <= us < end), in ascending order. */
    fun activeAt(us: Long): IntArray {
        val result = ArrayList<Int>()
        var i = upperBound(us) - 1
        val floor = us - maxSpanUs
        while (i >= 0 && onUs[i] >= floor) {
            if (endUs[i] > us) result.add(i)
            i--
        }
        result.reverse()
        return result.toIntArray()
    }

    /** Index of the measure that contains [us], or -1 before the first measure / without measures. */
    fun measureAt(us: Long): Int {
        var lo = 0; var hi = measureUs.size
        while (lo < hi) { val mid = (lo + hi) ushr 1; if (measureUs[mid] <= us) lo = mid + 1 else hi = mid }
        return lo - 1
    }

    fun measureEndUs(index: Int, durationUs: Long): Long =
        if (index + 1 < measureUs.size) measureUs[index + 1] else durationUs

    /** Occurrence of the notated measure [id] closest to [nearUs] (repeats share one id). */
    fun measureOccurrence(id: String, nearUs: Long): Int {
        val target = ids.indexOf(id)
        if (target < 0) return -1
        var best = -1; var bestDistance = Long.MAX_VALUE
        for (m in measureUs.indices) {
            if (measureIdIndex[m] != target) continue
            val d = kotlin.math.abs(measureUs[m] - nearUs)
            if (d < bestDistance) { best = m; bestDistance = d }
        }
        return best
    }

    companion object {
        fun fromVariant(file: PlnFile, v: PlnFile.Variant): NoteTimeline {
            val n = v.noteCount()
            val on = LongArray(n); val end = LongArray(n); val p = ByteArray(n); val h = ByteArray(n); val id = IntArray(n)
            for (i in 0 until n) {
                on[i] = v.onMs[i] * 1000L
                end[i] = (v.onMs[i].toLong() + maxOf(1, v.durMs[i])) * 1000L
                p[i] = v.pitch[i]; h[i] = v.hand[i]; id[i] = v.idIndex[i]
            }
            val mUs = LongArray(v.measureCount()) { v.measureMs[it] * 1000L }
            return NoteTimeline(on, end, p, h, id, file.ids, mUs, v.measureIdIndex.copyOf(), v.measureNumber.copyOf())
        }

        /** Pairs note on/off per part and pitch (first in, first out). */
        fun fromPerformance(perf: Performance, partHand: IntArray): NoteTimeline {
            val open = HashMap<Int, ArrayDeque<Long>>()
            val rows = ArrayList<LongArray>()
            for (i in 0 until perf.size()) {
                val kind = perf.kind[i].toInt()
                if (kind == Performance.CONTROL) continue
                val part = perf.part[i].toInt(); val pitch = perf.data1[i].toInt()
                val key = part * 128 + pitch
                if (kind == Performance.NOTE_ON) open.getOrPut(key) { ArrayDeque() }.addLast(perf.timeUs[i])
                else open[key]?.removeFirstOrNull()?.let { start ->
                    rows.add(longArrayOf(start, maxOf(perf.timeUs[i], start + 1000), pitch.toLong(), partHand.getOrElse(part) { HAND_UNKNOWN }.toLong()))
                }
            }
            for ((key, starts) in open) for (start in starts) {
                rows.add(longArrayOf(start, perf.durationUs, (key % 128).toLong(), partHand.getOrElse(key / 128) { HAND_UNKNOWN }.toLong()))
            }
            rows.sortWith(compareBy<LongArray> { it[0] }.thenBy { it[2] })
            val n = rows.size
            return NoteTimeline(
                LongArray(n) { rows[it][0] }, LongArray(n) { rows[it][1] },
                ByteArray(n) { rows[it][2].toByte() }, ByteArray(n) { rows[it][3].toByte() },
                IntArray(n) { -1 }, emptyList(), LongArray(0), IntArray(0), IntArray(0),
            )
        }
    }
}
