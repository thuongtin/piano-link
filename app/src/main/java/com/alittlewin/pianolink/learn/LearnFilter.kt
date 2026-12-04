package com.alittlewin.pianolink.learn

import com.alittlewin.pianolink.library.fold

/** Completion filter for lessons in "Học đàn" (mutually exclusive). */
enum class LessonCompletion(val label: String) {
    UNLEARNT("Chưa đạt"),
    LEARNT("Đã đạt"),
}

/** Hand filter for lessons in "Học đàn". */
enum class LessonHandFilter(val mask: Int, val label: String) {
    RIGHT(0b01, "Tay phải"),
    LEFT(0b10, "Tay trái"),
    BOTH(0b11, "Hai tay");

    companion object {
        fun of(hands: Int): LessonHandFilter = when (hands) {
            RIGHT.mask -> RIGHT
            LEFT.mask -> LEFT
            else -> BOTH
        }
    }
}

/**
 * Indexed lesson paired with its stage metadata and pre-folded search text
 * for instant, accent-insensitive Vietnamese search.
 */
data class LessonEntry(
    val lesson: Lesson,
    val stage: Stage,
    val stageIndex: Int,
    val number: Int,
    val courseIndex: Int,
    val searchText: String,
    val foldedTitle: String,
) {
    val stageLabel: String get() = "${stage.level} · ${stage.title} · Bài $number"
}

/** Search and chip filter state for the course screen. */
data class LearnFilter(
    val query: String = "",
    val pinnedOnly: Boolean = false,
    val recentOnly: Boolean = false,
    val dueOnly: Boolean = false,
    val completion: LessonCompletion? = null,
    val levels: Set<String> = emptySet(),
    val hands: Set<LessonHandFilter> = emptySet(),
) {
    val activeFilterCount: Int
        get() = (if (pinnedOnly) 1 else 0) +
            (if (recentOnly) 1 else 0) +
            (if (dueOnly) 1 else 0) +
            (if (completion != null) 1 else 0) +
            levels.size +
            hands.size

    val isActive: Boolean
        get() = query.isNotBlank() || activeFilterCount > 0

    fun clearFilters(): LearnFilter = LearnFilter(query = query)

    fun apply(
        entries: List<LessonEntry>,
        stars: Map<String, Int>,
        pinnedIds: List<String>,
        recentIds: List<String>,
        dueIds: Set<String>,
    ): List<LessonEntry> {
        val words = fold(query).trim().split(WHITESPACE).filter { it.isNotEmpty() }
        val normalizedQuery = words.joinToString(" ")
        val pinnedSet = if (pinnedOnly) pinnedIds.toSet() else emptySet()
        val recentSet = if (recentOnly) recentIds.toSet() else emptySet()

        val filtered = entries.filter { entry ->
            val id = entry.lesson.id
            (words.isEmpty() || words.all { entry.searchText.contains(it) }) &&
                (!pinnedOnly || id in pinnedSet) &&
                (!recentOnly || id in recentSet) &&
                (!dueOnly || id in dueIds) &&
                when (completion) {
                    null -> true
                    LessonCompletion.UNLEARNT -> !Curriculum.learnt(stars[id] ?: 0)
                    LessonCompletion.LEARNT -> Curriculum.learnt(stars[id] ?: 0)
                } &&
                (levels.isEmpty() || entry.stage.level in levels) &&
                (hands.isEmpty() || LessonHandFilter.of(entry.lesson.hands) in hands)
        }

        return when {
            words.isNotEmpty() -> {
                filtered.sortedWith(
                    compareBy<LessonEntry>(
                        { matchRank(it, normalizedQuery, words) },
                        { it.courseIndex },
                    ),
                )
            }
            recentOnly -> {
                val rank = recentIds.withIndex().associate { it.value to it.index }
                filtered.sortedWith(compareBy<LessonEntry>({ rank[it.lesson.id] ?: Int.MAX_VALUE }, { it.courseIndex }))
            }
            pinnedOnly -> {
                val rank = pinnedIds.withIndex().associate { it.value to it.index }
                filtered.sortedWith(compareBy<LessonEntry>({ rank[it.lesson.id] ?: Int.MAX_VALUE }, { it.courseIndex }))
            }
            else -> filtered
        }
    }

    companion object {
        private val WHITESPACE = Regex("\\s+")

        fun handsLabel(hands: Int): String = LessonHandFilter.of(hands).label

        /** Flattens stages into searchable entries in course order. */
        fun index(stages: List<Stage>): List<LessonEntry> {
            val out = ArrayList<LessonEntry>()
            var courseIdx = 0
            stages.forEachIndexed { sIdx, stage ->
                val stageIndex = sIdx + 1
                stage.lessons.forEachIndexed { lIdx, lesson ->
                    val number = lIdx + 1
                    val foldedTitle = fold(lesson.title)
                    val searchText = fold(
                        buildList {
                            add(lesson.title)
                            if (lesson.goal.isNotBlank()) add(lesson.goal)
                            addAll(lesson.tips)
                            add(stage.title)
                            add(stage.level)
                            lesson.keyName?.let(::add)
                            lesson.key?.let(::add)
                            lesson.meter?.let(::add)
                            add(handsLabel(lesson.hands))
                            if (lesson.pedal) add("pedal")
                            if (lesson.reading) add("đọc nốt")
                            add("bài $number")
                            add("chặng $stageIndex")
                        }.joinToString(" "),
                    )
                    out.add(LessonEntry(lesson, stage, stageIndex, number, courseIdx++, searchText, foldedTitle))
                }
            }
            return out
        }

        /**
         * Quick-access list for "Bài đang tập": pinned lessons first (most recently pinned first),
         * followed by recently opened lessons not already pinned, capped at [maxItems].
         */
        fun quickAccess(
            entries: List<LessonEntry>,
            pinnedIds: List<String>,
            recentIds: List<String>,
            maxItems: Int = 5,
        ): List<LessonEntry> {
            if (maxItems <= 0 || entries.isEmpty()) return emptyList()
            val byId = entries.associateBy { it.lesson.id }
            val result = ArrayList<LessonEntry>(maxItems)
            val seen = HashSet<String>(maxItems)
            for (id in pinnedIds) {
                val entry = byId[id] ?: continue
                if (seen.add(id)) {
                    result.add(entry)
                    if (result.size >= maxItems) return result
                }
            }
            for (id in recentIds) {
                val entry = byId[id] ?: continue
                if (seen.add(id)) {
                    result.add(entry)
                    if (result.size >= maxItems) return result
                }
            }
            return result
        }

        /** Searches course lessons by text query only, ordered by title relevance then course order. */
        fun search(entries: List<LessonEntry>, query: String): List<LessonEntry> {
            if (query.isBlank() || entries.isEmpty()) return emptyList()
            return LearnFilter(query = query).apply(
                entries = entries,
                stars = emptyMap(),
                pinnedIds = emptyList(),
                recentIds = emptyList(),
                dueIds = emptySet(),
            )
        }

        private fun matchRank(entry: LessonEntry, normalizedQuery: String, words: List<String>): Int = when {
            entry.foldedTitle.startsWith(normalizedQuery) -> 0
            entry.foldedTitle.contains(normalizedQuery) -> 1
            words.all { entry.foldedTitle.contains(it) } -> 2
            words.any { entry.foldedTitle.contains(it) } -> 3
            else -> 4
        }
    }
}
