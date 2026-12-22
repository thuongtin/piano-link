package com.alittlewin.pianolink.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountBalance
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Spa
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.alittlewin.pianolink.app.PianoViewModel
import com.alittlewin.pianolink.library.LibraryCollection
import com.alittlewin.pianolink.library.LibraryFilter
import com.alittlewin.pianolink.library.Mood
import com.alittlewin.pianolink.library.Piece
import kotlinx.coroutines.flow.first

internal fun LibraryCollection.icon() = when (this) {
    LibraryCollection.FILM -> Icons.Rounded.Movie
    LibraryCollection.VIETNAM -> Icons.Rounded.MusicNote
    LibraryCollection.MODERN -> Icons.Rounded.Spa
    LibraryCollection.MINE -> Icons.Rounded.FolderOpen
    LibraryCollection.CLASSICAL -> Icons.Rounded.AccountBalance
}

/** The filter with nothing chosen among what the browse pane offers; search, length, key and so on stay. */
private fun LibraryFilter.browseAll() =
    copy(favoritesOnly = false, recentOnly = false, collections = emptySet(), moods = emptySet(), composers = emptySet())

/** Left pane on wide windows: one tap shows one shelf of the library. Combinations are in the filter sheet. */
@Composable
internal fun BrowsePane(vm: PianoViewModel, all: List<Piece>, filter: LibraryFilter, modifier: Modifier = Modifier) {
    val favorites by vm.favorites.collectAsStateWithLifecycle()
    val pinned by vm.pinnedLessons.collectAsStateWithLifecycle()
    val recent by vm.recent.collectAsStateWithLifecycle()
    val composers = remember(all) { composerCounts(all) }
    val ids = remember(all) { all.mapTo(HashSet()) { it.id } }
    val collections = remember(all) { LibraryCollection.entries.map { c -> c to all.count { it.collection == c } }.filter { it.second > 0 } }
    val moods = remember(all) { Mood.entries.filter { it != Mood.FILM }.map { m -> m to all.count { m in it.moods } }.filter { it.second > 0 } }
    fun show(to: (LibraryFilter) -> LibraryFilter) = vm.updateFilter { to(it.browseAll()) }
    LazyColumn(modifier.fillMaxHeight(), contentPadding = PaddingValues(start = 12.dp, end = 8.dp, bottom = 16.dp)) {
        item { Shelf("Tất cả", all.size, filter == filter.browseAll(), Icons.Rounded.LibraryMusic) { show { it } } }
        item { Shelf("Yêu thích", favorites.count { it in ids } + pinned.size, filter.favoritesOnly, Icons.Rounded.Favorite) { show { it.copy(favoritesOnly = true) } } }
        item { Shelf("Mở gần đây", recent.count { it in ids }, filter.recentOnly, Icons.Rounded.History) { show { it.copy(recentOnly = true) } } }
        if (collections.size > 1) {
            item { ShelfTitle("Bộ sưu tập") }
            items(collections, key = { "c:" + it.first.key }) { (c, n) ->
                Shelf(c.label, n, c in filter.collections, c.icon()) { show { it.copy(collections = setOf(c)) } }
            }
        }
        if (moods.isNotEmpty()) {
            item { ShelfTitle("Tâm trạng") }
            items(moods, key = { "m:" + it.first.key }) { (m, n) ->
                Shelf(m.label, n, m in filter.moods, null) { show { it.copy(moods = setOf(m)) } }
            }
        }
        item { ShelfTitle("Tác giả") }
        items(composers, key = { "a:" + it.first }) { (name, n) ->
            Shelf(name, n, name in filter.composers, null) { show { it.copy(composers = setOf(name)) } }
        }
    }
}

@Composable
private fun ShelfTitle(text: String) = Text(text, Modifier.padding(start = 14.dp, top = 18.dp, bottom = 6.dp).semantics { heading() },
    style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)

@Composable
private fun Shelf(label: String, count: Int, selected: Boolean, icon: ImageVector?, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Surface(selected = selected, onClick = onClick, shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth(),
        color = if (selected) colors.secondaryContainer else Color.Transparent,
        contentColor = if (selected) colors.onSecondaryContainer else colors.onSurface) {
        Row(Modifier.heightIn(min = 48.dp).padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            if (icon != null) { Icon(icon, null, Modifier.size(20.dp)); Spacer(Modifier.width(12.dp)) }
            Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text("$count", Modifier.padding(start = 8.dp), style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
        }
    }
}

/** The single row of quick filters on narrow windows. */
@Composable
internal fun QuickFilterRow(vm: PianoViewModel, all: List<Piece>, filter: LibraryFilter, onComposers: () -> Unit, modifier: Modifier = Modifier) {
    val margin = windowSize().margin
    val collections = remember(all) { LibraryCollection.entries.filter { c -> c != LibraryCollection.CLASSICAL && all.any { it.collection == c } } }
    val moods = remember(all) { Mood.entries.filter { m -> m != Mood.FILM && all.any { m in it.moods } } }
    LazyRow(modifier, contentPadding = PaddingValues(horizontal = margin), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        item { Quick("Yêu thích", filter.favoritesOnly, Icons.Rounded.Favorite) { vm.updateFilter { it.copy(favoritesOnly = !it.favoritesOnly) } } }
        item { Quick("Gần đây", filter.recentOnly, Icons.Rounded.History) { vm.updateFilter { it.copy(recentOnly = !it.recentOnly) } } }
        item {
            val label = when (filter.composers.size) { 0 -> "Tác giả"; 1 -> filter.composers.first(); else -> "${filter.composers.size} tác giả" }
            FilterChip(filter.composers.isNotEmpty(), onComposers, { Text(label) },
                trailingIcon = { Icon(Icons.Rounded.ArrowDropDown, "Chọn tác giả", Modifier.size(20.dp)) })
        }
        item { Quick("Có bản nhạc", filter.sheetOnly, null) { vm.updateFilter { it.copy(sheetOnly = !it.sheetOnly) } } }
        items(collections, key = { "c:" + it.key }) { c ->
            Quick(c.label, c in filter.collections, c.icon()) { vm.updateFilter { it.copy(collections = it.collections.toggle(c, c !in it.collections)) } }
        }
        items(moods, key = { "m:" + it.key }) { m ->
            Quick(m.label, m in filter.moods, null) { vm.updateFilter { it.copy(moods = it.moods.toggle(m, m !in it.moods)) } }
        }
    }
}

@Composable
private fun Quick(label: String, selected: Boolean, icon: ImageVector?, onClick: () -> Unit) =
    FilterChip(selected, onClick, { Text(label) }, leadingIcon = icon?.let { { Icon(it, null, Modifier.size(18.dp)) } })
