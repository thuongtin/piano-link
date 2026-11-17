package com.alittlewin.pianolink.practice

import android.content.Context
import androidx.core.content.edit
import com.alittlewin.pianolink.learn.LearnProgress
import com.alittlewin.pianolink.learn.LearnerProfiles
import org.json.JSONArray
import org.json.JSONObject

/** What the user chose on the practice sheet. [hands]: bit0 right hand, bit1 left hand (the hands the user plays). */
data class PracticeConfig(
    val mode: Int = PracticeSession.MODE_WAIT,
    val hands: Int = 0b01,
    /** After a loop pass of 90% or better, raise the speed by 5% (up to 100%). */
    val progressive: Boolean = false,
)

/** Display-ready counters of a run or one loop pass. */
data class PracticeScore(
    val correct: Int = 0,
    val wrong: Int = 0,
    val missed: Int = 0,
    val accuracy: Int = 100,
    val onTimePercent: Int = 100,
    val meanOffsetMs: Int = 0,
    val chords: Int = 0,
    /** Signed mean offset: positive late, negative early. */
    val leanMs: Int = 0,
    /** Playing in time: long notes (a quarter or more) held long enough, and let go too soon. */
    val heldOk: Int = 0,
    val heldShort: Int = 0,
    /** Pedal lessons: bars whose pedal was changed in time, out of [pedalBars]. */
    val pedalOk: Int = 0,
    val pedalBars: Int = 0,
) {
    val graded: Int get() = correct + wrong + missed

    companion object {
        fun of(stats: PracticeSession.Stats, mode: Int) = PracticeScore(
            correct = stats.correct,
            wrong = stats.wrong,
            missed = stats.missed,
            accuracy = stats.accuracy(),
            onTimePercent = stats.onTimePercent(mode),
            meanOffsetMs = (stats.meanOffsetUs() / 1000).toInt(),
            chords = stats.chordsDone,
            leanMs = (stats.meanSignedOffsetUs() / 1000).toInt(),
        )
    }
}

/** Live state of the practice bar. [expected]: keys to strike next (wait mode), ascending. */
data class PracticeProgress(
    val config: PracticeConfig,
    val noteCount: Int,
    val total: PracticeScore = PracticeScore(),
    val lastPass: PracticeScore? = null,
    val passes: Int = 0,
    val waiting: Boolean = false,
    val expected: List<Int> = emptyList(),
)

/** One finished run, kept per piece on this device. */
data class PracticeResult(
    val atMillis: Long,
    val mode: Int,
    val hands: Int,
    val speedPermille: Int,
    val score: PracticeScore,
    /** The run reached the end of the piece (or the loop was played at least once). */
    val complete: Boolean,
) {
    fun toJson(): JSONObject = JSONObject()
        .put("at", atMillis).put("mode", mode).put("hands", hands).put("speed", speedPermille)
        .put("correct", score.correct).put("wrong", score.wrong).put("missed", score.missed)
        .put("accuracy", score.accuracy).put("onTime", score.onTimePercent).put("offsetMs", score.meanOffsetMs).put("leanMs", score.leanMs)
        .put("chords", score.chords).put("complete", complete)
        .put("heldOk", score.heldOk).put("heldShort", score.heldShort).put("pedalOk", score.pedalOk).put("pedalBars", score.pedalBars)

    companion object {
        fun fromJson(o: JSONObject) = PracticeResult(
            atMillis = o.optLong("at"),
            mode = o.optInt("mode", PracticeSession.MODE_WAIT),
            hands = o.optInt("hands", 0b11),
            speedPermille = o.optInt("speed", 1000),
            score = PracticeScore(
                correct = o.optInt("correct"), wrong = o.optInt("wrong"), missed = o.optInt("missed"),
                accuracy = o.optInt("accuracy", 100), onTimePercent = o.optInt("onTime", 100),
                meanOffsetMs = o.optInt("offsetMs"), chords = o.optInt("chords"), leanMs = o.optInt("leanMs"),
                heldOk = o.optInt("heldOk"), heldShort = o.optInt("heldShort"),
                pedalOk = o.optInt("pedalOk"), pedalBars = o.optInt("pedalBars"),
            ),
            complete = o.optBoolean("complete"),
        )
    }
}

/** Practice results per piece (newest first, at most [KEEP]); stays on the device. */
class PracticeHistory(context: Context, profileId: String = LearnerProfiles.MAIN) {
    private val prefs = context.getSharedPreferences(LearnProgress.prefsName("practice", profileId), Context.MODE_PRIVATE)

    fun list(pieceId: String): List<PracticeResult> {
        val raw = prefs.getString(pieceId, null) ?: return emptyList()
        return runCatching {
            val array = JSONArray(raw)
            (0 until array.length()).map { PracticeResult.fromJson(array.getJSONObject(it)) }
        }.getOrDefault(emptyList())
    }

    fun add(pieceId: String, result: PracticeResult): List<PracticeResult> {
        val next = (listOf(result) + list(pieceId)).take(KEEP)
        val array = JSONArray()
        next.forEach { array.put(it.toJson()) }
        prefs.edit { putString(pieceId, array.toString()) }
        return next
    }

    private companion object { const val KEEP = 30 }
}
