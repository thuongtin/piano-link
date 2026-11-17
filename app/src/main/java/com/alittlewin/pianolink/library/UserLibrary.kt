package com.alittlewin.pianolink.library

import android.content.Context
import com.alittlewin.pianolink.midi.MidiFile
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import org.json.JSONArray
import org.json.JSONObject

/**
 * "Nhạc của tôi": MIDI files the user imported. Each file is copied into app-private storage
 * (`files/mine/<id>.mid`) and listed in `files/mine/index.json`, so it stays playable after
 * the original file moves or the picker permission expires.
 */
class UserLibrary(context: Context) {
    private val dir = File(context.filesDir, "mine").apply { mkdirs() }
    private val index = File(dir, "index.json")

    fun file(piece: Piece): File = File(dir, piece.midiPath ?: throw IOException("Thiếu file MIDI"))

    @Synchronized
    fun list(): List<Piece> = readIndex().let { arr -> (0 until arr.length()).mapNotNull { toPiece(arr.getJSONObject(it)) } }

    /** Validates [bytes] as MIDI, stores a copy and returns the new (or already imported) piece. */
    @Synchronized
    fun import(displayName: String, bytes: ByteArray): Piece {
        val song = MidiFile.parse(bytes) // throws on anything that is not a playable MIDI file
        if (song.events.isEmpty()) throw IOException("File không có nốt nào")
        val id = "mine-" + sha256(bytes).take(12)
        val arr = readIndex()
        for (i in 0 until arr.length()) if (arr.getJSONObject(i).getString("id") == id) return toPiece(arr.getJSONObject(i))!!
        val name = "$id.mid"
        val tmp = File(dir, "$name.tmp")
        tmp.writeBytes(bytes)
        if (!tmp.renameTo(File(dir, name))) { tmp.delete(); throw IOException("Không lưu được file") }
        val title = displayName.substringBeforeLast('.').ifBlank { "Bài nhập" }
        val entry = JSONObject()
            .put("id", id).put("title", title).put("file", name)
            .put("durationMs", song.durationMicros / 1000).put("added", System.currentTimeMillis())
        arr.put(entry)
        writeIndex(arr)
        return toPiece(entry)!!
    }

    @Synchronized
    fun delete(id: String) {
        val arr = readIndex()
        val next = JSONArray()
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            if (o.getString("id") == id) File(dir, o.getString("file")).delete() else next.put(o)
        }
        writeIndex(next)
    }

    private fun readIndex(): JSONArray =
        if (index.exists()) runCatching { JSONObject(index.readText()).getJSONArray("entries") }.getOrElse { JSONArray() } else JSONArray()

    private fun writeIndex(arr: JSONArray) {
        val tmp = File(dir, "index.json.tmp")
        tmp.writeText(JSONObject().put("entries", arr).toString())
        if (!tmp.renameTo(index)) throw IOException("Không lưu được danh sách")
    }

    private fun toPiece(o: JSONObject): Piece? {
        val file = o.optString("file").takeIf { it.isNotEmpty() && File(dir, it).exists() } ?: return null
        val duration = o.optLong("durationMs", 0)
        return Piece(
            id = o.getString("id"), kind = KIND, composer = "Nhạc của tôi", coComposers = emptyList(), attributedTo = null,
            composerDates = null, title = o.getString("title"), movement = null, catalogNo = null, year = null, key = null,
            keyEstimated = false, mode = null, meter = null, tempoBpm = null, durationMs = duration, durationNoRepeatMs = duration,
            hasRepeats = false, measures = null, noteCount = 0, maxNotesPerSecond = null, handSource = "inferred",
            crossStaffNotes = 0, dynamicsMarks = 0, tracks = emptyList(),
            license = "File của bạn", licenseUrl = null, attribution = "Bạn nhập file này từ thiết bị.", provider = "Thiết bị",
            sourceUrl = null, scorePath = null, notesPath = null, midiPath = file, collection = LibraryCollection.MINE,
        )
    }

    private fun sha256(bytes: ByteArray) = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    companion object { const val KIND = "mine" }
}
