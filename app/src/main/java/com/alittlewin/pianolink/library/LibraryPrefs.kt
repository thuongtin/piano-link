package com.alittlewin.pianolink.library

import android.content.Context
import androidx.core.content.edit

/** Small per-device preferences: favorites, recently opened pieces and view options. */
class LibraryPrefs(context: Context) {
    private val prefs = context.getSharedPreferences("library", Context.MODE_PRIVATE)
    private val positions = context.getSharedPreferences("positions", Context.MODE_PRIVATE)

    /** Last listening position (µs) per piece, kept until the piece is stopped or finishes. */
    fun position(id: String): Long = positions.getLong(id, 0)
    fun setPosition(id: String, us: Long) {
        positions.edit { if (us > 0) putLong(id, us) else remove(id) }
    }

    fun favorites(): Set<String> = prefs.getStringSet(FAVORITES, emptySet())!!.toSet()
    fun setFavorite(id: String, on: Boolean): Set<String> {
        val next = favorites().toMutableSet().apply { if (on) add(id) else remove(id) }
        prefs.edit().putStringSet(FAVORITES, next).apply()
        return next
    }

    fun recent(): List<String> = prefs.getString(RECENT, "")!!.split(',').filter { it.isNotBlank() }
    fun touchRecent(id: String): List<String> {
        val next = (listOf(id) + recent().filter { it != id }).take(30)
        prefs.edit().putString(RECENT, next.joinToString(",")).apply()
        return next
    }

    var playRepeats: Boolean
        get() = prefs.getBoolean(REPEATS, true)
        set(value) { prefs.edit().putBoolean(REPEATS, value).apply() }
    var handTint: Boolean
        get() = prefs.getBoolean(TINT, true)
        set(value) { prefs.edit().putBoolean(TINT, value).apply() }
    var followScore: Boolean
        get() = prefs.getBoolean(FOLLOW, true)
        set(value) { prefs.edit().putBoolean(FOLLOW, value).apply() }
    var sheetScale: Int
        get() = prefs.getInt(SCALE, 38)
        set(value) { prefs.edit().putInt(SCALE, value).apply() }

    /** Live screen: always show all 88 keys instead of following the played range. */
    var liveFullKeyboard: Boolean
        get() = prefs.getBoolean(LIVE_FULL, false)
        set(value) { prefs.edit { putBoolean(LIVE_FULL, value) } }

    var askedNotifications: Boolean
        get() = prefs.getBoolean(ASKED_NOTIFICATIONS, false)
        set(value) { prefs.edit().putBoolean(ASKED_NOTIFICATIONS, value).apply() }

    private companion object {
        const val ASKED_NOTIFICATIONS = "asked_notifications"
        const val LIVE_FULL = "live_full_keyboard"
        const val FAVORITES = "favorites"
        const val RECENT = "recent"
        const val REPEATS = "play_repeats"
        const val TINT = "hand_tint"
        const val FOLLOW = "follow_score"
        const val SCALE = "sheet_scale"
    }
}
