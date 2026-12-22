package com.alittlewin.pianolink.library

enum class DurationBucket(val label: String, val range: LongRange) {
    SHORT("Dưới 3 phút", 0L until 180_000L),
    MEDIUM("3 - 6 phút", 180_000L until 360_000L),
    LONG("Trên 6 phút", 360_000L..Long.MAX_VALUE),
}

enum class SortOrder(val label: String) {
    COMPOSER("Nhà soạn nhạc"),
    TITLE("Tên bản nhạc"),
    SHORTEST("Ngắn trước"),
    LONGEST("Dài trước"),
    LIGHTEST("Thưa nốt trước"),
    RECENT("Mở gần đây"),
}

data class LibraryFilter(
    val query: String = "",
    val composers: Set<String> = emptySet(),
    val modes: Set<String> = emptySet(),
    val durations: Set<DurationBucket> = emptySet(),
    val densities: Set<Density> = emptySet(),
    val licenses: Set<String> = emptySet(),
    val moods: Set<Mood> = emptySet(),
    val collections: Set<LibraryCollection> = emptySet(),
    val sheetOnly: Boolean = false,
    val favoritesOnly: Boolean = false,
    /** Only pieces opened lately, newest first whatever [sort] says. */
    val recentOnly: Boolean = false,
    val sort: SortOrder = SortOrder.COMPOSER,
) {
    val activeCount: Int
        get() = composers.size + moods.size + collections.size + modes.size + durations.size + densities.size + licenses.size +
            (if (sheetOnly) 1 else 0) + (if (favoritesOnly) 1 else 0) + (if (recentOnly) 1 else 0)

    /** Whether [p] satisfies all metadata filters (everything except text query and piece-favorite state). */
    fun matchesMetadata(p: Piece): Boolean =
        (composers.isEmpty() || p.composer in composers) &&
            (modes.isEmpty() || (p.mode ?: "unknown") in modes) &&
            (durations.isEmpty() || durations.any { p.durationMs in it.range }) &&
            (densities.isEmpty() || p.density in densities) &&
            (licenses.isEmpty() || p.license in licenses) &&
            (moods.isEmpty() || p.moods.any { it in moods }) &&
            (collections.isEmpty() || p.collection in collections) &&
            (!sheetOnly || p.hasSheet)

    fun apply(all: List<Piece>, favorites: Set<String>, recent: List<String>): List<Piece> {
        val words = fold(query).split(' ').filter { it.isNotBlank() }
        val filtered = all.filter { p ->
            words.all { p.searchText.contains(it) } &&
                matchesMetadata(p) &&
                (!favoritesOnly || p.id in favorites) &&
                (!recentOnly || p.id in recent)
        }
        val byTitle = compareBy<Piece, String>(String.CASE_INSENSITIVE_ORDER) { it.title }.thenBy { it.movement ?: "" }
        return when (if (recentOnly) SortOrder.RECENT else sort) {
            SortOrder.COMPOSER -> filtered.sortedWith(compareBy<Piece> { it.composer }.then(naturalId))
            SortOrder.TITLE -> filtered.sortedWith(byTitle)
            SortOrder.SHORTEST -> filtered.sortedBy { it.durationMs }
            SortOrder.LONGEST -> filtered.sortedByDescending { it.durationMs }
            SortOrder.LIGHTEST -> filtered.sortedBy { it.maxNotesPerSecond ?: Int.MAX_VALUE }
            SortOrder.RECENT -> {
                val rank = recent.withIndex().associate { it.value to it.index }
                filtered.sortedWith(compareBy<Piece> { rank[it.id] ?: Int.MAX_VALUE }.then(naturalId))
            }
        }
    }

    companion object {
        /** Natural order of ids, so sonata2 sorts before sonata10 and L.1 before L.12. */
        val naturalId: Comparator<Piece> = Comparator { a, b -> natural(a.id, b.id) }

        fun natural(a: String, b: String): Int {
            var i = 0; var j = 0
            while (i < a.length && j < b.length) {
                val ca = a[i]; val cb = b[j]
                if (ca.isDigit() && cb.isDigit()) {
                    var ei = i; while (ei < a.length && a[ei].isDigit()) ei++
                    var ej = j; while (ej < b.length && b[ej].isDigit()) ej++
                    val na = a.substring(i, ei).trimStart('0'); val nb = b.substring(j, ej).trimStart('0')
                    if (na.length != nb.length) return na.length - nb.length
                    val c = na.compareTo(nb); if (c != 0) return c
                    i = ei; j = ej
                } else {
                    if (ca != cb) return ca - cb
                    i++; j++
                }
            }
            return (a.length - i) - (b.length - j)
        }
    }
}
