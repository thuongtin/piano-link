package com.alittlewin.pianolink.learn

import com.alittlewin.pianolink.library.Density
import com.alittlewin.pianolink.library.LibraryFilter
import com.alittlewin.pianolink.library.Piece
import com.alittlewin.pianolink.library.fold
import java.util.Locale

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

/** Parsed folded search query: explicit `chặng <n>` / `bài <n>` clauses plus free-text terms. */
private data class ParsedQuery(
    val stages: Set<Int>,
    val numbers: Set<Int>,
    val words: List<String>,
) {
    val normalizedWords: String get() = words.joinToString(" ")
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
        val parsed = parseQuery(query)
        val pinnedSet = if (pinnedOnly) pinnedIds.toSet() else emptySet()
        val recentSet = if (recentOnly) recentIds.toSet() else emptySet()

        val standaloneNumber = parsed.stages.isEmpty() &&
            parsed.numbers.isEmpty() &&
            parsed.words.size == 1 &&
            parsed.words[0].all(Char::isDigit)

        val filtered = entries.filter { entry ->
            val id = entry.lesson.id
            parsed.stages.all { entry.stageIndex == it } &&
                parsed.numbers.all { entry.number == it } &&
                (parsed.words.isEmpty() || parsed.words.all { matchesWord(entry, it, allowLessonPosition = standaloneNumber) }) &&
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
            parsed.words.isNotEmpty() -> {
                val normalized = parsed.normalizedWords
                filtered.sortedWith(
                    compareBy<LessonEntry>(
                        { matchRank(it, normalized, parsed.words) },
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

        /**
         * Flattens stages into searchable entries in course order.
         * Pass [libraryPieces] keyed by piece ID so catalog-backed lessons inherit key, meter,
         * composer and catalog number metadata from their referenced piece.
         */
        fun index(stages: List<Stage>, libraryPieces: Map<String, Piece> = emptyMap()): List<LessonEntry> {
            val out = ArrayList<LessonEntry>()
            var courseIdx = 0
            stages.forEachIndexed { sIdx, stage ->
                val stageIndex = sIdx + 1
                stage.lessons.forEachIndexed { lIdx, lesson ->
                    val number = lIdx + 1
                    val piece = lesson.libraryId?.let(libraryPieces::get)
                    val foldedTitle = fold(lesson.title)
                    val searchText = fold(
                        buildList {
                            add(lesson.title)
                            if (lesson.goal.isNotBlank()) add(lesson.goal)
                            addAll(lesson.tips)
                            add(stage.title)
                            add(stage.level)
                            lesson.keyName?.let(::add)
                            lesson.key?.let { k ->
                                add(k)
                                vietnameseKeyName(k)?.let(::add)
                            }
                            lesson.meter?.let(::add)
                            if (piece != null) {
                                add(piece.composer)
                                piece.catalogNo?.let(::add)
                                piece.key?.let { k ->
                                    add(k)
                                    vietnameseKeyName(k)?.let(::add)
                                }
                                piece.meter?.let(::add)
                            }
                            add(handsLabel(lesson.hands))
                            if (lesson.pedal) add("pedal")
                            if (lesson.reading) add("đọc nốt")
                        }.joinToString(" "),
                    )
                    out.add(LessonEntry(lesson, stage, stageIndex, number, courseIdx++, searchText, foldedTitle))
                }
            }
            return out
        }

        /**
         * Quick-access list for "Yêu thích & Gần đây": favorite lessons first (most recently favorited first),
         * followed by recently opened lessons not already favorited, capped at [maxItems].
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

        /** Favorite course lessons, optionally filtered by [query] with the same rules as [apply]. */
        fun favorites(entries: List<LessonEntry>, pinnedIds: List<String>, query: String = ""): List<LessonEntry> {
            if (pinnedIds.isEmpty() || entries.isEmpty()) return emptyList()
            return LearnFilter(query = query, pinnedOnly = true).apply(
                entries = entries,
                stars = emptyMap(),
                pinnedIds = pinnedIds,
                recentIds = emptyList(),
                dueIds = emptySet(),
            )
        }

        /**
         * Whether [lesson] satisfies the active metadata filters of [filter] (ignoring query and piece-favorite state).
         * Catalog-backed lessons delegate to their backing [Piece] in [piecesById]; generated exercises match the
         * metadata fields they carry (mode, duration, density, sheet) and fail filters they lack metadata for
         * (composer, license, mood, collection).
         */
        fun matchesLibraryMetadata(
            lesson: Lesson,
            filter: LibraryFilter,
            piecesById: Map<String, Piece>,
        ): Boolean {
            val libId = lesson.libraryId
            if (libId != null) {
                val backing = piecesById[libId] ?: return false
                return filter.matchesMetadata(backing)
            }
            return filter.composers.isEmpty() &&
                filter.licenses.isEmpty() &&
                filter.moods.isEmpty() &&
                filter.collections.isEmpty() &&
                (filter.modes.isEmpty() || (lesson.mode ?: "unknown") in filter.modes) &&
                (filter.durations.isEmpty() || filter.durations.any { lesson.durationMs in it.range }) &&
                (filter.densities.isEmpty() || Density.of(lesson.maxNotesPerSecond) in filter.densities) &&
                (!filter.sheetOnly || (lesson.scorePath != null && lesson.notesPath != null))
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

        private fun parseQuery(query: String): ParsedQuery {
            val raw = fold(query).trim().split(WHITESPACE).filter { it.isNotEmpty() }
            if (raw.isEmpty()) return ParsedQuery(emptySet(), emptySet(), emptyList())
            val stages = LinkedHashSet<Int>()
            val numbers = LinkedHashSet<Int>()
            val words = ArrayList<String>(raw.size)
            var i = 0
            while (i < raw.size) {
                val token = raw[i]
                val next = raw.getOrNull(i + 1)
                if ((token == "chang" || token == "bai") && next != null && next.all(Char::isDigit)) {
                    val value = next.toIntOrNull() ?: -1
                    if (token == "chang") stages.add(value) else numbers.add(value)
                    i += 2
                } else {
                    words.add(token)
                    i++
                }
            }
            return ParsedQuery(stages, numbers, words)
        }

        /** Converts a catalog key such as "C major" or "F♯ minor" to Vietnamese ("Đô trưởng", "Fa thăng thứ"). */
        private fun vietnameseKeyName(key: String): String? {
            val parts = key.trim().split(WHITESPACE)
            if (parts.size != 2 || parts[0].isEmpty()) return null
            val letter = parts[0]
            val note = when (letter[0].uppercaseChar()) {
                'C' -> "Đô"
                'D' -> "Rê"
                'E' -> "Mi"
                'F' -> "Fa"
                'G' -> "Sol"
                'A' -> "La"
                'B' -> "Si"
                else -> return null
            }
            val accidental = letter.drop(1)
                .replace("♯", " thăng").replace("#", " thăng")
                .replace("♭", " giáng").replace("b", " giáng")
            val mode = when (parts[1].lowercase(Locale.ROOT)) {
                "minor" -> "thứ"
                "major" -> "trưởng"
                else -> return null
            }
            return "$note$accidental $mode"
        }

        private fun matchesWord(entry: LessonEntry, word: String, allowLessonPosition: Boolean): Boolean =
            entry.searchText.contains(word) || (allowLessonPosition && word.toIntOrNull() == entry.number)

        private fun matchRank(entry: LessonEntry, normalizedQuery: String, words: List<String>): Int = when {
            entry.foldedTitle.startsWith(normalizedQuery) -> 0
            entry.foldedTitle.contains(normalizedQuery) -> 1
            words.all { entry.foldedTitle.contains(it) } -> 2
            words.any { entry.foldedTitle.contains(it) } -> 3
            else -> 4
        }
    }
}
