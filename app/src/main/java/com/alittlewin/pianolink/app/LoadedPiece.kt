package com.alittlewin.pianolink.app

import com.alittlewin.pianolink.library.Piece
import com.alittlewin.pianolink.midi.MidiFile
import com.alittlewin.pianolink.score.Performance
import com.alittlewin.pianolink.score.PlnFile
import org.json.JSONArray
import org.json.JSONObject

/** A piece prepared for playback: what the player sends and what the views light up. */
class LoadedPiece(
    val piece: Piece,
    val performance: Performance,
    val timeline: NoteTimeline,
    /** Hand of each performance part (score: part = hand; MIDI: part = track). */
    val partHand: IntArray,
    val variantName: String?,
    val availableVariants: List<String>,
    /** JSON {"rh":[ids],"lh":[ids]} for the sheet's static hand colouring, null without a sheet. */
    val handsJson: String?,
    val usesPedal: Boolean,
) {
    val durationUs: Long get() = performance.durationUs
    val hands: Set<Int> = (0 until performance.partCount).map { partHand.getOrElse(it) { HAND_UNKNOWN } }.toSet()
    val canSplitHands: Boolean get() = HAND_RIGHT in hands && HAND_LEFT in hands

    /** Performance-part mute mask for a hand mask (bit0 right, bit1 left). */
    fun partMask(mutedHands: Int): Int {
        var mask = 0
        for (part in 0 until performance.partCount) {
            val hand = partHand.getOrElse(part) { HAND_UNKNOWN }
            if (hand != HAND_UNKNOWN && (mutedHands and (1 shl hand)) != 0) mask = mask or (1 shl part)
        }
        return mask
    }

    companion object {
        fun fromScore(piece: Piece, file: PlnFile, preferRepeats: Boolean): LoadedPiece {
            val names = file.variants.map { it.name }
            val variant = (if (preferRepeats) file.variant("repeat") else file.variant("norep"))
                ?: file.variants.first()
            val timeline = NoteTimeline.fromVariant(file, variant)
            val rh = LinkedHashSet<String>(); val lh = LinkedHashSet<String>()
            for (i in 0 until variant.noteCount()) {
                val id = file.ids[variant.idIndex[i]]
                if (variant.hand[i].toInt() == PlnFile.HAND_RIGHT) rh.add(id) else lh.add(id)
            }
            val hands = JSONObject().put("rh", JSONArray(rh.toList())).put("lh", JSONArray(lh.toList())).toString()
            return LoadedPiece(piece, Performance.fromVariant(variant), timeline, intArrayOf(HAND_RIGHT, HAND_LEFT),
                variant.name, names, hands, usesPedal = false)
        }

        fun fromMidi(piece: Piece, song: MidiFile.Song): LoadedPiece {
            val perf = Performance.fromSong(song)
            val partHand = inferHands(piece, perf)
            val usesPedal = (0 until perf.size()).any { perf.kind[it].toInt() == Performance.CONTROL }
            return LoadedPiece(piece, perf, NoteTimeline.fromPerformance(perf, partHand), partHand,
                null, emptyList(), null, usesPedal)
        }

        /**
         * Catalog hints win ("right"/"left" per track). Otherwise, with exactly two
         * tracks that carry notes, the higher average pitch is the right hand.
         */
        private fun inferHands(piece: Piece, perf: Performance): IntArray {
            val hands = IntArray(Performance.MAX_PARTS) { HAND_UNKNOWN }
            val hinted = piece.tracks.filter { it.handHint == "right" || it.handHint == "left" }
            if (hinted.isNotEmpty()) {
                for (t in hinted) if (t.index in hands.indices) hands[t.index] = if (t.handHint == "right") HAND_RIGHT else HAND_LEFT
                return hands
            }
            val sum = LongArray(Performance.MAX_PARTS); val count = IntArray(Performance.MAX_PARTS)
            for (i in 0 until perf.size()) {
                if (perf.kind[i].toInt() != Performance.NOTE_ON) continue
                val part = perf.part[i].toInt(); sum[part] += perf.data1[i]; count[part]++
            }
            val used = (0 until Performance.MAX_PARTS).filter { count[it] > 0 }
            if (used.size == 2) {
                val (a, b) = used
                val upper = if (sum[a] * count[b] >= sum[b] * count[a]) a else b
                hands[upper] = HAND_RIGHT; hands[if (upper == a) b else a] = HAND_LEFT
            }
            return hands
        }
    }
}
