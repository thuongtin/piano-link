package com.alittlewin.pianolink.learn

import android.content.res.AssetManager
import com.alittlewin.pianolink.library.CatalogLoader
import com.alittlewin.pianolink.library.Piece
import org.json.JSONArray
import org.json.JSONObject

/**
 * One step of the course (`assets/library/learn/curriculum.json`, written by
 * tools/score-pipeline/build-lessons.mjs). Either a generated exercise with its own
 * score, or a pointer to a piece of the library ([libraryId]).
 */
data class Lesson(
    val id: String,
    val title: String,
    val goal: String,
    val tips: List<String>,
    val libraryId: String? = null,
    /** Hands that have notes: bit0 right, bit1 left. */
    val hands: Int = 0b11,
    val keyName: String? = null,
    val key: String? = null,
    val mode: String? = null,
    val meter: String? = null,
    val bpm: Int? = null,
    val measures: Int = 0,
    val noteCount: Int = 0,
    val durationMs: Long = 0,
    val maxNotesPerSecond: Int? = null,
    val scorePath: String? = null,
    val notesPath: String? = null,
    /** Finger digit (1..5, 0 = none) per PLN id index. */
    val fingers: String = "",
    /** Note-reading lesson: no lit keys, no note names, only the staff. */
    val reading: Boolean = false,
    /** Pedal lesson: the sustain pedal is checked at each bar. */
    val pedal: Boolean = false,
) {
    val isLibraryPiece: Boolean get() = libraryId != null
    fun finger(idIndex: Int): Int = fingers.getOrNull(idIndex)?.digitToIntOrNull() ?: 0

    /** The exercise as a playable piece; library lessons use the catalog entry instead. */
    fun toPiece(stage: Stage): Piece = Piece(
        id = PIECE_PREFIX + id, kind = KIND, composer = stage.title, coComposers = emptyList(), attributedTo = null,
        composerDates = null, title = title, movement = null, catalogNo = null, year = null, key = key,
        keyEstimated = false, mode = mode, meter = meter, tempoBpm = bpm, durationMs = durationMs,
        durationNoRepeatMs = durationMs, hasRepeats = false, measures = measures, noteCount = noteCount,
        maxNotesPerSecond = maxNotesPerSecond, handSource = "explicit", crossStaffNotes = 0, dynamicsMarks = 0,
        tracks = emptyList(), license = "Bài tập của Piano Link", licenseUrl = null,
        attribution = "Bài tập do Piano Link soạn. Giai điệu là dân ca hoặc tác phẩm thuộc phạm vi công cộng; Hanon số 1 trích từ \"Le Pianiste virtuose\" (1873).",
        provider = "Piano Link · Học đàn", sourceUrl = null, scorePath = scorePath, notesPath = notesPath, midiPath = null,
    )

    companion object {
        const val KIND = "lesson"
        const val PIECE_PREFIX = "lesson:"
    }
}

data class Stage(val id: String, val level: String, val title: String, val summary: String, val lessons: List<Lesson>)

/** A lesson with its place in the course. */
data class LessonRef(val lesson: Lesson, val stage: Stage, val number: Int, val next: Lesson?)

object Curriculum {
    private const val PATH = "${CatalogLoader.ROOT}/learn/curriculum.json"

    fun load(assets: AssetManager): List<Stage> = parse(assets.open(PATH).use { it.readBytes().toString(Charsets.UTF_8) })

    fun parse(json: String): List<Stage> {
        val stages = JSONObject(json).getJSONArray("stages")
        return (0 until stages.length()).map { i ->
            val s = stages.getJSONObject(i)
            val lessons = s.getJSONArray("lessons")
            Stage(s.getString("id"), s.getString("level"), s.getString("title"), s.optString("summary"),
                (0 until lessons.length()).map { lesson(lessons.getJSONObject(it)) })
        }
    }

    private fun lesson(o: JSONObject): Lesson {
        val base = Lesson(o.getString("id"), o.getString("title"), o.optString("goal"), o.optJSONArray("tips").strings())
        if (!o.isNull("libraryId")) return base.copy(libraryId = o.getString("libraryId"))
        return base.copy(
            hands = when (o.optString("hands")) { "right" -> 0b01; "left" -> 0b10; else -> 0b11 },
            keyName = o.str("keyName"), key = o.str("key"), mode = o.str("mode"), meter = o.str("meter"),
            bpm = if (o.isNull("bpm")) null else o.optInt("bpm"),
            measures = o.optInt("measures"), noteCount = o.optInt("noteCount"), durationMs = o.optLong("durationMs"),
            maxNotesPerSecond = if (o.isNull("maxNotesPerSecond")) null else o.optInt("maxNotesPerSecond"),
            scorePath = o.str("score"), notesPath = o.str("notes"), fingers = o.optString("fingers"),
            reading = o.optBoolean("reading"), pedal = o.optBoolean("pedal"),
        )
    }

    /** Lessons whose library piece is missing are dropped; stages left empty disappear. */
    fun available(stages: List<Stage>, libraryIds: Set<String>): List<Stage> = stages.mapNotNull { stage ->
        val kept = stage.lessons.filter { it.libraryId == null || it.libraryId in libraryIds }
        if (kept.isEmpty()) null else stage.copy(lessons = kept)
    }

    fun find(stages: List<Stage>, lessonId: String): LessonRef? {
        val flat = stages.flatMap { s -> s.lessons.map { s to it } }
        val at = flat.indexOfFirst { it.second.id == lessonId }
        if (at < 0) return null
        val (stage, lesson) = flat[at]
        return LessonRef(lesson, stage, stage.lessons.indexOf(lesson) + 1, flat.getOrNull(at + 1)?.second)
    }

    /** First lesson not learnt yet (played in time, [LearnProgress.LEARNT_STARS]), in course order; null when all are. */
    fun nextUp(stages: List<Stage>, stars: Map<String, Int>): Lesson? =
        stages.asSequence().flatMap { it.lessons.asSequence() }.firstOrNull { !learnt(stars[it.id] ?: 0) }

    fun learnt(stars: Int): Boolean = stars >= LearnProgress.LEARNT_STARS

    private fun JSONObject.str(name: String): String? = if (isNull(name)) null else optString(name).takeIf { it.isNotBlank() }
    private fun JSONArray?.strings(): List<String> = if (this == null) emptyList() else (0 until length()).map { getString(it) }
}
