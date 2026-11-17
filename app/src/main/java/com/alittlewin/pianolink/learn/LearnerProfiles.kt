package com.alittlewin.pianolink.learn

import android.content.Context
import androidx.core.content.edit
import org.json.JSONArray
import org.json.JSONObject

/** Someone who learns on this device, with their own stars, steps, reviews and practice results. */
data class Learner(val id: String, val name: String)

/**
 * The learners of this device (for example a parent and a child) and who is learning now.
 * The first learner ([MAIN]) owns the progress recorded before profiles existed.
 * Also keeps what belongs to the device rather than a person: the measured Bluetooth delay.
 */
class LearnerProfiles(context: Context) {
    private val prefs = context.getSharedPreferences("learners", Context.MODE_PRIVATE)

    fun all(): List<Learner> {
        val stored = runCatching {
            val array = JSONArray(prefs.getString(LIST, "[]"))
            (0 until array.length()).map { array.getJSONObject(it).let { o -> Learner(o.getString("id"), o.getString("name")) } }
        }.getOrDefault(emptyList())
        val main = stored.firstOrNull { it.id == MAIN } ?: Learner(MAIN, DEFAULT_NAME)
        return listOf(main) + stored.filter { it.id != MAIN }
    }

    var currentId: String
        get() = prefs.getString(CURRENT, MAIN)?.takeIf { id -> all().any { it.id == id } } ?: MAIN
        set(value) = prefs.edit { putString(CURRENT, value) }

    fun current(): Learner = all().first { it.id == currentId }

    /** Adds a learner and returns it; the name is trimmed and kept short. */
    fun add(name: String): Learner {
        val learner = Learner("p" + System.currentTimeMillis().toString(36), cleanName(name))
        save(all() + learner)
        return learner
    }

    fun rename(id: String, name: String) = save(all().map { if (it.id == id) it.copy(name = cleanName(name)) else it })

    /** Removes a learner (never the first one) and their saved progress. */
    fun remove(context: Context, id: String) {
        if (id == MAIN) return
        save(all().filter { it.id != id })
        if (prefs.getString(CURRENT, MAIN) == id) currentId = MAIN
        for (base in listOf("learn", "practice")) {
            context.getSharedPreferences(LearnProgress.prefsName(base, id), Context.MODE_PRIVATE).edit { clear() }
        }
    }

    /** Bluetooth delay of this device and piano in ms (0 until measured); keys are graded this much earlier. */
    var inputLatencyMs: Int
        get() = prefs.getInt(LATENCY, 0)
        set(value) = prefs.edit { putInt(LATENCY, value.coerceIn(0, 250)) }

    private fun save(list: List<Learner>) {
        val array = JSONArray()
        list.forEach { array.put(JSONObject().put("id", it.id).put("name", it.name)) }
        prefs.edit { putString(LIST, array.toString()) }
    }

    private fun cleanName(name: String): String = name.trim().replace(Regex("\\s+"), " ").take(24).ifBlank { "Người học" }

    companion object {
        const val MAIN = "main"
        const val DEFAULT_NAME = "Tôi"
        private const val LIST = "list"
        private const val CURRENT = "current"
        private const val LATENCY = "input_latency_ms"
    }
}
