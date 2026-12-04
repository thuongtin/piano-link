package com.alittlewin.pianolink.library

import android.content.res.AssetManager
import com.alittlewin.pianolink.midi.MidiFile
import java.text.Normalizer
import java.util.Locale
import org.json.JSONArray
import org.json.JSONObject

data class TrackInfo(val index: Int, val name: String?, val handHint: String?, val notes: Int)

/** One playable entry of the bundled library (`assets/library/catalog.json`). */
data class Piece(
    val id: String,
    val kind: String,
    val composer: String,
    val coComposers: List<String>,
    val attributedTo: String?,
    val composerDates: String?,
    val title: String,
    val movement: String?,
    val catalogNo: String?,
    val year: String?,
    val key: String?,
    val keyEstimated: Boolean,
    val mode: String?,
    val meter: String?,
    val tempoBpm: Int?,
    val durationMs: Long,
    val durationNoRepeatMs: Long,
    val hasRepeats: Boolean,
    val measures: Int?,
    val noteCount: Int,
    val maxNotesPerSecond: Int?,
    val handSource: String,
    val crossStaffNotes: Int,
    val dynamicsMarks: Int,
    val tracks: List<TrackInfo>,
    val license: String,
    val licenseUrl: String?,
    val attribution: String,
    val provider: String,
    val sourceUrl: String?,
    val scorePath: String?,
    val notesPath: String?,
    val midiPath: String?,
    val collection: LibraryCollection = LibraryCollection.CLASSICAL,
    val work: String? = null,
    val arranger: String? = null,
    val moods: Set<Mood> = emptySet(),
    val personalUse: Boolean = false,
    val scoreFormat: String? = null,
) {
    val hasSheet: Boolean get() = scorePath != null && notesPath != null
    val composerLine: String
        get() = buildString {
            append(composer)
            if (coComposers.isNotEmpty()) append(" & ").append(coComposers.joinToString(" & "))
        }
    val searchText: String by lazy {
        fold(listOfNotNull(title, movement, composer, catalogNo, key, attributedTo, year, provider, work, arranger)
            .plus(coComposers).plus(moods.map { it.label }).plus(collection.label).joinToString(" "))
    }
    val density: Density get() = Density.of(maxNotesPerSecond)
}

/** Listening mood labels; keys match `MOODS` in tools/score-pipeline/lib.mjs. */
enum class Mood(val key: String, val label: String) {
    RELAX("relax", "Thư giãn"),
    EPIC("epic", "Epic"),
    FOCUS("focus", "Tập trung"),
    ROMANTIC("romantic", "Lãng mạn"),
    PLAYFUL("playful", "Vui tươi"),
    SAD("sad", "Buồn"),
    SLEEP("sleep", "Ru ngủ"),
    FILM("film", "Nhạc phim");
    companion object {
        fun of(key: String): Mood? = entries.firstOrNull { it.key == key }
    }
}

enum class LibraryCollection(val key: String, val label: String) {
    CLASSICAL("classical", "Cổ điển"),
    FILM("film", "Nhạc phim"),
    VIETNAM("vietnam", "Nhạc Việt"),
    MODERN("modern", "Piano thư giãn"),
    MINE("mine", "Nhạc của tôi");
    companion object {
        fun of(key: String?): LibraryCollection = entries.firstOrNull { it.key == key } ?: CLASSICAL
    }
}

enum class Density(val label: String) {
    LIGHT("Thưa"), MEDIUM("Vừa"), DENSE("Dày"), UNKNOWN("Chưa rõ");
    companion object {
        fun of(peak: Int?): Density = when {
            peak == null -> UNKNOWN
            peak <= 25 -> LIGHT
            peak <= 40 -> MEDIUM
            else -> DENSE
        }
    }
}

private val DIACRITICS = Regex("\\p{Mn}+")

/** Lowercase, diacritics removed, so "mozart" matches "Mozart" and "muller" matches "Müller". */
fun fold(text: String): String =
    Normalizer.normalize(text, Normalizer.Form.NFD)
        .replace(DIACRITICS, "")
        .replace('đ', 'd')
        .replace('Đ', 'D')
        .lowercase(Locale.ROOT)

object CatalogLoader {
    const val ROOT = "library"

    fun load(assets: AssetManager): List<Piece> {
        val json = assets.open("$ROOT/catalog.json").use { it.readBytes().toString(Charsets.UTF_8) }
        val entries = JSONObject(json).getJSONArray("entries")
        return (0 until entries.length()).map { parse(entries.getJSONObject(it), assets) }
    }

    private fun parse(o: JSONObject, assets: AssetManager): Piece {
        val kind = o.getString("kind")
        val midiPath = o.optJSONObject("midi")?.getString("path")
        var duration = o.optLong("durationMs", 0)
        if (duration <= 0 && midiPath != null) {
            // MIDI-only entries carry no precomputed duration; parse the (small) file once.
            duration = runCatching {
                MidiFile.parse(assets.open("$ROOT/$midiPath").use { it.readBytes() }).durationMicros / 1000
            }.getOrDefault(0)
        }
        return Piece(
            id = o.getString("id"),
            kind = kind,
            composer = o.getString("composer"),
            coComposers = o.optJSONArray("coComposers").strings(),
            attributedTo = o.str("attributedTo"),
            composerDates = o.str("composerDates"),
            title = o.getString("title"),
            movement = o.str("movement"),
            catalogNo = o.str("catalogNo"),
            year = o.str("year"),
            key = o.str("key"),
            keyEstimated = o.optBoolean("keyEstimated", false),
            mode = o.str("mode"),
            meter = o.str("meter"),
            tempoBpm = if (o.isNull("tempoBpm")) null else o.optInt("tempoBpm"),
            durationMs = duration,
            durationNoRepeatMs = if (o.isNull("durationNoRepeatMs")) duration else o.optLong("durationNoRepeatMs", duration),
            hasRepeats = o.optBoolean("hasRepeats", false),
            measures = if (o.isNull("measures")) null else o.optInt("measures"),
            noteCount = o.optInt("noteCount", 0),
            maxNotesPerSecond = if (o.isNull("maxNotesPerSecond")) null else o.optInt("maxNotesPerSecond"),
            handSource = o.optString("handSource", "unknown"),
            crossStaffNotes = o.optInt("crossStaffNotes", 0),
            dynamicsMarks = o.optInt("dynamicsMarks", 0),
            tracks = o.optJSONArray("tracks")?.let { a ->
                (0 until a.length()).map { i ->
                    val t = a.getJSONObject(i)
                    TrackInfo(t.getInt("index"), t.str("name"), t.str("handHint"), t.optInt("notes", 0))
                }
            } ?: emptyList(),
            license = o.getString("license"),
            licenseUrl = o.str("licenseUrl"),
            attribution = o.optString("attribution", ""),
            provider = o.optString("provider", ""),
            sourceUrl = o.str("sourceUrl"),
            scorePath = o.optJSONObject("score")?.getString("path"),
            notesPath = o.optJSONObject("notes")?.getString("path"),
            midiPath = midiPath,
            collection = LibraryCollection.of(o.str("collection")),
            work = o.str("work"),
            arranger = o.str("arranger"),
            moods = o.optJSONArray("moods").strings().mapNotNull(Mood::of).toSet(),
            personalUse = o.optBoolean("personalUse", false),
            scoreFormat = o.optJSONObject("score")?.optString("format")?.takeIf { it.isNotBlank() },
        )
    }

    private fun JSONObject.str(name: String): String? = if (isNull(name)) null else optString(name).takeIf { it.isNotBlank() }
    private fun JSONArray?.strings(): List<String> = if (this == null) emptyList() else (0 until length()).map { getString(it) }
}
