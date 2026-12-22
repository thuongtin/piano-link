package com.alittlewin.pianolink.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridItemSpanScope
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.FilterList
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.alittlewin.pianolink.app.PianoViewModel
import com.alittlewin.pianolink.learn.LearnFilter
import com.alittlewin.pianolink.learn.Lesson
import com.alittlewin.pianolink.library.LibraryCollection
import com.alittlewin.pianolink.library.LibraryFilter
import com.alittlewin.pianolink.library.Piece
import com.alittlewin.pianolink.library.SortOrder

private const val LESSON_PREVIEW = 5

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun LibraryScreen(
    vm: PianoViewModel,
    onPiano: () -> Unit,
    onSettings: () -> Unit,
    onOpen: (Piece) -> Unit,
    onOpenLesson: (Lesson) -> Unit,
    onPlayAll: (pieces: List<Piece>, shuffle: Boolean, title: String) -> Unit,
    onOpenFile: () -> Unit,
    onLearnWithQuery: (String) -> Unit,
    onLearnFavorites: (String) -> Unit,
) {
    val all by vm.pieces.collectAsStateWithLifecycle()
    val visible by vm.visible.collectAsStateWithLifecycle()
    val filter by vm.filter.collectAsStateWithLifecycle()
    val favorites by vm.favorites.collectAsStateWithLifecycle()
    val entries by vm.lessonEntries.collectAsStateWithLifecycle()
    val pinned by vm.pinnedLessons.collectAsStateWithLifecycle()
    val stars by vm.stars.collectAsStateWithLifecycle()
    val connection by vm.connection.collectAsStateWithLifecycle()
    val player by vm.player.collectAsStateWithLifecycle()
    val catalogError by vm.catalogError.collectAsStateWithLifecycle()
    val byId = remember(all) { all.associateBy { it.id } }
    // Lessons that belong with what is on screen: the favourite ones, or those matching the search.
    val lessons = remember(entries, pinned, filter, byId) {
        when {
            filter.favoritesOnly -> LearnFilter.favorites(entries, pinned, filter.query)
                .filter { !filter.recentOnly && LearnFilter.matchesLibraryMetadata(it.lesson, filter, byId) }
            else -> LearnFilter.search(entries, filter.query)
        }
    }
    var showFilters by rememberSaveable { mutableStateOf(false) }
    var showComposers by rememberSaveable { mutableStateOf(false) }
    val list = rememberLazyGridState()
    // A changed filter starts from the top; coming back to this screen keeps the place.
    var shownFilter by rememberSaveable { mutableIntStateOf(filter.hashCode()) }
    LaunchedEffect(filter) {
        if (shownFilter != filter.hashCode()) { shownFilter = filter.hashCode(); list.scrollToItem(0) }
    }
    // Scrolling the list puts the on-screen keyboard away so the results are visible.
    val focus = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val hideKeyboard = { keyboard?.hide(); focus.clearFocus() }
    LaunchedEffect(list.isScrollInProgress) { if (list.isScrollInProgress) hideKeyboard() }
    val size = windowSize()
    val clearAll = { vm.updateFilter { LibraryFilter(sort = it.sort) } }

    Column(Modifier.fillMaxSize()) {
        ScreenHeader("Thư viện", subtitle = if (size.roomy) null else if (all.isEmpty()) null else "${all.size} bản nhạc") {
            if (size.roomy) TextButton(onClick = onOpenFile, modifier = Modifier.heightIn(min = 48.dp)) {
                Icon(Icons.Rounded.FolderOpen, null, Modifier.size(20.dp)); Spacer(Modifier.width(8.dp)); Text("Mở file MIDI")
            } else IconButton(onClick = onOpenFile) { Icon(Icons.Rounded.FolderOpen, "Mở file MIDI") }
            HeaderActions(connection, onPiano, onSettings)
        }
        Row(Modifier.fillMaxSize()) {
            if (size.twoPane) BrowsePane(vm, all, filter, Modifier.width(264.dp))
            BoxWithConstraints(Modifier.weight(1f).fillMaxHeight()) {
                val columns = if (maxWidth >= 760.dp) 2 else 1
                val margin = size.margin
                Column(Modifier.fillMaxSize()) {
                    Row(Modifier.fillMaxWidth().padding(horizontal = margin), verticalAlignment = Alignment.CenterVertically) {
                        SearchField(filter.query, { q -> vm.updateFilter { it.copy(query = q) } }, Modifier.weight(1f))
                        Spacer(Modifier.width(8.dp))
                        // The count sits inside the label, so it is read out and never clipped.
                        FilterChip(filter.activeCount > 0, { hideKeyboard(); showFilters = true },
                            { Text(if (filter.activeCount > 0) "Bộ lọc · ${filter.activeCount}" else "Bộ lọc") },
                            leadingIcon = { Icon(Icons.Rounded.FilterList, null, Modifier.size(18.dp)) })
                    }
                    if (!size.twoPane) QuickFilterRow(vm, all, filter, { hideKeyboard(); showComposers = true }, Modifier.padding(top = 4.dp))
                    if (all.isNotEmpty()) SummaryRow(filter, visible, vm, onPlayAll, Modifier.padding(horizontal = margin))
                    val currentId = player.loaded?.piece?.id ?: player.loadingId
                    val full: LazyGridItemSpanScope.() -> GridItemSpan = { GridItemSpan(maxLineSpan) }
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(columns),
                        state = list,
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(start = margin - 12.dp, end = margin - 12.dp, bottom = 24.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        catalogError?.let { error ->
                            item(key = "error", span = full) {
                                ErrorCard(error, Modifier.padding(12.dp)) { TextButton(onClick = vm::loadLibrary) { Text("Thử lại") } }
                            }
                        }
                        if (all.isEmpty() && catalogError == null) item(key = "loading", span = full) {
                            Column(Modifier.padding(48.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                CircularProgressIndicator()
                                Text("Đang tải thư viện…", Modifier.padding(top = 16.dp), style = MaterialTheme.typography.bodyLarge)
                            }
                        }
                        if (lessons.isNotEmpty()) {
                            item(key = "lessons", span = full) {
                                SectionTitle(if (filter.favoritesOnly) "Bài học yêu thích · ${lessons.size}" else "Trong khóa học · ${lessons.size}",
                                    Modifier.padding(start = 12.dp)) {
                                    TextButton(onClick = {
                                        hideKeyboard()
                                        if (filter.favoritesOnly) onLearnFavorites(filter.query) else onLearnWithQuery(filter.query)
                                    }) { Text(if (lessons.size > LESSON_PREVIEW) "Xem tất cả" else "Mở Học đàn") }
                                }
                            }
                            gridItems(lessons.take(LESSON_PREVIEW), key = { "l:" + it.lesson.id }) { e ->
                                LessonRow(e, stars[e.lesson.id] ?: 0, e.lesson.id in pinned, { hideKeyboard(); onOpenLesson(e.lesson) },
                                    { vm.togglePinLesson(e.lesson.id) })
                            }
                            if (visible.isNotEmpty()) item(key = "pieces", span = full) {
                                SectionTitle("Bản nhạc · ${visible.size}", Modifier.padding(start = 12.dp, top = 8.dp))
                            }
                        }
                        if (all.isNotEmpty() && visible.isEmpty()) item(key = "empty", span = full) {
                            NoPieces(filter, all, clearAll, onOpenFile)
                        }
                        val row: @Composable (Piece, Boolean) -> Unit = { piece, composer ->
                            PieceRow(piece, piece.id in favorites, piece.id == currentId, { hideKeyboard(); onOpen(piece) },
                                { vm.toggleFavorite(piece.id) }, showComposer = composer)
                        }
                        if (filter.sort == SortOrder.COMPOSER && !filter.recentOnly) {
                            visible.groupBy { it.composer }.forEach { (composer, pieces) ->
                                stickyHeader(key = "h:$composer") { ComposerHeader(composer, pieces.size) }
                                gridItems(pieces, key = { it.id }) { row(it, false) }
                            }
                        } else gridItems(visible, key = { it.id }) { row(it, true) }
                    }
                }
            }
        }
    }

    if (showFilters) FilterSheet(all, filter, visible.size, if (filter.favoritesOnly) lessons.size else 0, vm) { showFilters = false }
    if (showComposers) ComposerSheet(all, filter, visible.size, vm) { showComposers = false }
}

/** Compact one-line search box (48 dp); the placeholder never wraps. */
@Composable
internal fun SearchField(
    query: String,
    onChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String = "Tìm bài, tác giả, K. 331…",
    description: String = "Tìm kiếm bản nhạc",
) {
    val colors = MaterialTheme.colorScheme
    val focus = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    Surface(shape = CircleShape, color = colors.surfaceContainerHigh, modifier = modifier.height(48.dp)) {
        Row(Modifier.padding(start = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.Search, null, Modifier.size(20.dp), tint = colors.onSurfaceVariant)
            Spacer(Modifier.width(10.dp))
            Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                if (query.isEmpty()) {
                    Text(placeholder, style = MaterialTheme.typography.bodyLarge, color = colors.onSurfaceVariant,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                BasicTextField(
                    value = query,
                    onValueChange = onChange,
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodyLarge.copy(color = colors.onSurface),
                    cursorBrush = SolidColor(colors.primary),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { keyboard?.hide(); focus.clearFocus() }),
                    modifier = Modifier.fillMaxWidth().semantics { contentDescription = description },
                )
            }
            if (query.isNotEmpty()) IconButton(onClick = { onChange("") }) {
                Icon(Icons.Rounded.Close, "Xóa tìm kiếm", Modifier.size(20.dp))
            }
        }
    }
}

/** What the list shows, how many, and what to do with all of it: play in order, shuffled (no repeats), or sort. */
@Composable
private fun SummaryRow(
    filter: LibraryFilter,
    visible: List<Piece>,
    vm: PianoViewModel,
    onPlayAll: (List<Piece>, Boolean, String) -> Unit,
    modifier: Modifier,
) {
    val filtered = filter.activeCount > 0 || filter.query.isNotBlank()
    val title = if (filtered) queueTitle(filter) else "Tất cả"
    val roomy = windowSize().roomy
    var sortMenu by remember { mutableStateOf(false) }
    Row(modifier.fillMaxWidth().heightIn(min = 56.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("$title · ${visible.size} bản", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (filtered && visible.isNotEmpty()) {
            if (roomy) {
                TextButton(onClick = { onPlayAll(visible, false, title) }, modifier = Modifier.heightIn(min = 48.dp)) {
                    Icon(Icons.Rounded.PlayArrow, null, Modifier.size(20.dp)); Spacer(Modifier.width(6.dp)); Text("Phát tất cả")
                }
                TextButton(onClick = { onPlayAll(visible, true, title) }, modifier = Modifier.heightIn(min = 48.dp)) {
                    Icon(Icons.Rounded.Shuffle, null, Modifier.size(20.dp)); Spacer(Modifier.width(6.dp)); Text("Ngẫu nhiên")
                }
            } else {
                IconButton(onClick = { onPlayAll(visible, false, title) }) { Icon(Icons.Rounded.PlayArrow, "Phát tất cả") }
                IconButton(onClick = { onPlayAll(visible, true, title) }) { Icon(Icons.Rounded.Shuffle, "Phát ngẫu nhiên") }
            }
        }
        // Recents have one order: newest first.
        if (!filter.recentOnly) Box {
            if (roomy) TextButton(onClick = { sortMenu = true }, modifier = Modifier.heightIn(min = 48.dp)) {
                Icon(Icons.AutoMirrored.Rounded.Sort, "Sắp xếp", Modifier.size(20.dp)); Spacer(Modifier.width(6.dp)); Text(filter.sort.label, maxLines = 1)
            } else IconButton(onClick = { sortMenu = true }) { Icon(Icons.AutoMirrored.Rounded.Sort, "Sắp xếp: ${filter.sort.label}") }
            DropdownMenu(expanded = sortMenu, onDismissRequest = { sortMenu = false }) {
                SortOrder.entries.forEach { order ->
                    DropdownMenuItem(
                        text = { Text(order.label) },
                        leadingIcon = { if (order == filter.sort) Icon(Icons.Rounded.Check, "Đang chọn") },
                        onClick = { sortMenu = false; vm.updateFilter { it.copy(sort = order) } },
                    )
                }
            }
        }
    }
}

@Composable
private fun ComposerHeader(composer: String, count: Int) {
    Surface(color = MaterialTheme.colorScheme.background, modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(composer, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary, modifier = Modifier.semantics { heading() })
            Text("$count bản", Modifier.padding(start = 10.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** An empty list says why it is empty and offers the matching way out. */
@Composable
private fun NoPieces(filter: LibraryFilter, all: List<Piece>, onClear: () -> Unit, onOpenFile: () -> Unit) {
    val only = filter.copy(sort = SortOrder.COMPOSER)
    when {
        only == LibraryFilter(favoritesOnly = true) -> EmptyState(Icons.Rounded.FavoriteBorder, "Chưa có bản nhạc yêu thích",
            "Bấm hình trái tim ở một bản nhạc để giữ nó ở đây và ở Trang chủ.") { OutlinedButton(onClick = onClear) { Text("Xem tất cả ${all.size} bản") } }
        only == LibraryFilter(recentOnly = true) -> EmptyState(Icons.Rounded.History, "Chưa mở bản nhạc nào",
            "Các bản mở gần đây sẽ nằm ở đây.") { OutlinedButton(onClick = onClear) { Text("Xem tất cả ${all.size} bản") } }
        only == LibraryFilter(collections = setOf(LibraryCollection.MINE)) -> EmptyState(Icons.Rounded.FolderOpen, "Chưa có nhạc của bạn",
            "Mở một file MIDI để thêm vào đây.") { OutlinedButton(onClick = onOpenFile) { Text("Mở file MIDI") } }
        else -> EmptyState(Icons.Rounded.Search, "Không có bản nhạc nào khớp", "Thử bớt từ tìm kiếm hoặc bỏ bớt bộ lọc.") {
            OutlinedButton(onClick = onClear) { Text("Xóa tìm kiếm và bộ lọc") }
        }
    }
}

/** Name of the filtered list, as the player and the notification show it ("Thư giãn · 3/42"). */
private fun queueTitle(f: LibraryFilter): String {
    val parts = f.collections.map { it.label } + f.moods.map { it.label } + f.composers.toList()
    return when {
        parts.isNotEmpty() -> parts.take(2).joinToString(", ") + if (parts.size > 2) " +${parts.size - 2}" else ""
        f.favoritesOnly -> "Yêu thích"
        f.recentOnly -> "Mở gần đây"
        f.query.isNotBlank() -> "\u201c${f.query.trim()}\u201d"
        else -> "Bộ lọc"
    }
}
