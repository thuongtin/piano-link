package com.alittlewin.pianolink.learn

import android.content.Context
import androidx.core.content.edit
import com.alittlewin.pianolink.practice.PracticeSession

/** A learnt lesson due for review on [dueMillis]; [level] indexes [LearnProgress.REVIEW_DAYS]. */
data class Review(val lessonId: String, val dueMillis: Long, val level: Int)

/**
 * Stars per lesson (0..3), the steps passed, the review plan and the lesson opened last, for one
 * learner ([profileId], see [LearnerProfiles]); stays on this device.
 */
class LearnProgress(context: Context, val profileId: String = LearnerProfiles.MAIN) {
    private val prefs = context.getSharedPreferences(prefsName("learn", profileId), Context.MODE_PRIVATE)

    fun stars(): Map<String, Int> = prefs.all.mapNotNull { (k, v) ->
        if (k.startsWith(STAR) && v is Int) k.removePrefix(STAR) to v else null
    }.toMap()

    /** Keeps the best result; returns the stars now stored. */
    fun award(lessonId: String, stars: Int): Int {
        val best = maxOf(prefs.getInt(STAR + lessonId, 0), stars.coerceIn(0, MAX_STARS))
        prefs.edit { putInt(STAR + lessonId, best) }
        return best
    }

    /** Keys of the steps ([LessonSteps.key]) passed in each lesson. */
    fun steps(): Map<String, Set<String>> = prefs.all.mapNotNull { (k, v) ->
        if (k.startsWith(STEPS) && v is Set<*>) k.removePrefix(STEPS) to v.filterIsInstance<String>().toSet() else null
    }.toMap()

    /** Records a passed step; returns the lesson's passed steps. */
    fun passStep(lessonId: String, step: String): Set<String> {
        val now = (prefs.getStringSet(STEPS + lessonId, null).orEmpty() + step).toSet()
        prefs.edit { putStringSet(STEPS + lessonId, HashSet(now)) }
        return now
    }

    fun reviews(): List<Review> = prefs.all.mapNotNull { (k, v) ->
        if (!k.startsWith(REVIEW) || v !is String) return@mapNotNull null
        val parts = v.split(',')
        val due = parts.getOrNull(0)?.toLongOrNull() ?: return@mapNotNull null
        Review(k.removePrefix(REVIEW), due, parts.getOrNull(1)?.toIntOrNull()?.coerceIn(0, REVIEW_DAYS.lastIndex) ?: 0)
    }.sortedBy { it.dueMillis }

    /**
     * Updates the review plan after a complete in-time run of the whole lesson that earned [stars].
     * A lesson enters the plan when first learnt; when due, a good run moves it to the next
     * interval and a weak one brings it back tomorrow. Runs before the due date change nothing.
     */
    fun review(lessonId: String, stars: Int, nowMillis: Long): Review? {
        val current = reviews().firstOrNull { it.lessonId == lessonId }
        val good = stars >= LEARNT_STARS
        val next = when {
            current == null -> if (good) Review(lessonId, nowMillis + days(REVIEW_DAYS[0]), 0) else null
            nowMillis < current.dueMillis -> current
            good -> (current.level + 1).coerceAtMost(REVIEW_DAYS.lastIndex).let { Review(lessonId, nowMillis + days(REVIEW_DAYS[it]), it) }
            else -> Review(lessonId, nowMillis + days(REVIEW_DAYS[0]), 0)
        } ?: return null
        if (next != current) prefs.edit { putString(REVIEW + lessonId, "${next.dueMillis},${next.level}") }
        return next
    }

    var lastLesson: String?
        get() = prefs.getString(LAST, null)
        set(value) = prefs.edit { putString(LAST, value) }

    /** Favorite course lessons for this learner (stored under legacy "pinned" key), newest favorited first. */
    @Synchronized
    fun pinnedLessons(): List<String> =
        prefs.getString(PINNED, "")?.split(',')?.filter { it.isNotBlank() }?.distinct().orEmpty()

    /** Marks or unmarks [lessonId] as a favorite lesson for this learner; returns the updated ordered list. */
    @Synchronized
    fun setPinnedLesson(lessonId: String, pinned: Boolean): List<String> {
        if (lessonId.isBlank()) return pinnedLessons()
        val current = pinnedLessons()
        val next = if (pinned) listOf(lessonId) + current.filter { it != lessonId } else current.filter { it != lessonId }
        prefs.edit { putString(PINNED, next.joinToString(",")) }
        return next
    }

    /** Atomically toggles the favorite state of [lessonId] for this learner. */
    @Synchronized
    fun togglePinnedLesson(lessonId: String): List<String> =
        setPinnedLesson(lessonId, lessonId !in pinnedLessons())

    /** Recently opened lessons for this learner (newest first, capped at [MAX_RECENT]). */
    @Synchronized
    fun recentLessons(): List<String> {
        val raw = prefs.getString(RECENT, null)
        if (raw != null) return raw.split(',').filter { it.isNotBlank() }.distinct().take(MAX_RECENT)
        return listOfNotNull(lastLesson?.takeIf { it.isNotBlank() })
    }

    /** Records [lessonId] as the most recently opened lesson (also updates [lastLesson]). */
    @Synchronized
    fun touchRecentLesson(lessonId: String): List<String> {
        if (lessonId.isBlank()) return recentLessons()
        val next = (listOf(lessonId) + recentLessons().filter { it != lessonId }).take(MAX_RECENT)
        prefs.edit {
            putString(LAST, lessonId)
            putString(RECENT, next.joinToString(","))
        }
        return next
    }

    /** Click on every beat while a lesson plays. */
    var click: Boolean
        get() = prefs.getBoolean(CLICK, true)
        set(value) = prefs.edit { putBoolean(CLICK, value) }

    /** One bar of count-in before a rhythm run or the model. */
    var countIn: Boolean
        get() = prefs.getBoolean(COUNT_IN, true)
        set(value) = prefs.edit { putBoolean(COUNT_IN, value) }

    companion object {
        const val MAX_STARS = 3
        const val MAX_RECENT = 8
        private const val STAR = "star:"
        private const val STEPS = "steps:"
        private const val LAST = "last"
        private const val PINNED = "pinned"
        private const val RECENT = "recent"
        private const val CLICK = "click"
        private const val COUNT_IN = "count_in"
        private const val REVIEW = "review:"
        /** Days until the next review after each good review (spaced repetition). */
        val REVIEW_DAYS = intArrayOf(1, 3, 7, 14, 30)
        private fun days(n: Int): Long = n * 86_400_000L

        /** Storage name of a learner: the first learner keeps the original name, so old progress stays theirs. */
        fun prefsName(base: String, profileId: String): String = if (profileId == LearnerProfiles.MAIN) base else "${base}_$profileId"
        const val PASS_ACCURACY = 90
        const val RHYTHM_ACCURACY = 80
        /** Share of correct notes within the on-time window needed for 2 stars, and for 3. */
        const val RHYTHM_ON_TIME = 60
        const val FULL_ON_TIME = 80
        /** 2 stars need at least this speed; 3 stars need 100%. */
        const val RHYTHM_MIN_SPEED = 750
        /** A lesson counts as learnt (and "Học tiếp" moves on) from this many stars: it was played in time. */
        const val LEARNT_STARS = 2

        /**
         * Stars a finished run earns. Only a complete run with every hand of the lesson counts:
         * 1 = right notes (90% or better, any mode), 2 = in time (rhythm mode, 80% right, 60% on time, speed 75% or more),
         * 3 = in time at full speed (rhythm mode, 90% right, 80% on time, speed 100% or more).
         */
        fun starsFor(complete: Boolean, mode: Int, hands: Int, lessonHands: Int, accuracy: Int, onTimePercent: Int, speedPermille: Int): Int {
            if (!complete || hands and lessonHands != lessonHands) return 0
            val rhythm = mode == PracticeSession.MODE_RHYTHM
            return when {
                rhythm && accuracy >= PASS_ACCURACY && onTimePercent >= FULL_ON_TIME && speedPermille >= 1000 -> 3
                rhythm && accuracy >= RHYTHM_ACCURACY && onTimePercent >= RHYTHM_ON_TIME && speedPermille >= RHYTHM_MIN_SPEED -> 2
                accuracy >= PASS_ACCURACY -> 1
                else -> 0
            }
        }
    }
}
