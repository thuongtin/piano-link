package com.alittlewin.pianolink.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.BluetoothConnected
import androidx.compose.material.icons.rounded.BluetoothDisabled
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.FilterList
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Spa
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.Piano
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material.icons.rounded.School
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.alittlewin.pianolink.app.ConnectionState
import com.alittlewin.pianolink.app.PianoViewModel
import com.alittlewin.pianolink.app.TransportMode
import com.alittlewin.pianolink.learn.Curriculum
import com.alittlewin.pianolink.learn.LearnFilter
import com.alittlewin.pianolink.learn.Lesson
import com.alittlewin.pianolink.learn.LessonEntry
import com.alittlewin.pianolink.library.Density
import com.alittlewin.pianolink.library.DurationBucket
import com.alittlewin.pianolink.library.LibraryCollection
import com.alittlewin.pianolink.library.LibraryFilter
import com.alittlewin.pianolink.library.Mood
import com.alittlewin.pianolink.library.Piece
import com.alittlewin.pianolink.library.SortOrder

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun LibraryScreen(
    vm: PianoViewModel,
    onConnect: () -> Unit,
    onOpen: (Piece) -> Unit,
    onOpenLesson: (Lesson) -> Unit,
    onPlayAll: (pieces: List<Piece>, shuffle: Boolean, title: String) -> Unit,
    onShowPlayer: () -> Unit,
    onOpenFile: () -> Unit,
    onAbout: () -> Unit,
    onLive: () -> Unit,
    onLearn: () -> Unit,
    onLearnWithQuery: (String) -> Unit,
    onLearnFavorites: (String) -> Unit,
) {
    val all by vm.pieces.collectAsStateWithLifecycle()
    val visible by vm.visible.collectAsStateWithLifecycle()
    val filter by vm.filter.collectAsStateWithLifecycle()
    val favorites by vm.favorites.collectAsStateWithLifecycle()
    val lessonEntries by vm.lessonEntries.collectAsStateWithLifecycle()
    val pinnedLessons by vm.pinnedLessons.collectAsStateWithLifecycle()
    val stars by vm.stars.collectAsStateWithLifecycle()
    val connection by vm.connection.collectAsStateWithLifecycle()
    val player by vm.player.collectAsStateWithLifecycle()
    val catalogError by vm.catalogError.collectAsStateWithLifecycle()
    val pinnedSet = remember(pinnedLessons) { pinnedLessons.toSet() }
    val piecesById = remember(all) { all.associateBy { it.id } }
    val isDefaultLibraryView = filter.query.isBlank() && filter.activeCount == 0
    val allFavoriteLessons = remember(lessonEntries, pinnedLessons) {
        LearnFilter.favorites(lessonEntries, pinnedLessons)
    }
    val favoriteLessonsInFilter = remember(lessonEntries, pinnedLessons, filter, piecesById) {
        if (!filter.favoritesOnly) {
            emptyList()
        } else {
            LearnFilter.favorites(lessonEntries, pinnedLessons, filter.query)
                .filter { LearnFilter.matchesLibraryMetadata(it.lesson, filter, piecesById) }
        }
    }
    val matchingLessons = remember(lessonEntries, filter.query, filter.favoritesOnly) {
        if (filter.favoritesOnly) emptyList() else LearnFilter.search(lessonEntries, filter.query)
    }
    val hasCourseResults = favoriteLessonsInFilter.isNotEmpty() || matchingLessons.isNotEmpty()
    var menu by remember { mutableStateOf(false) }
    var sortMenu by remember { mutableStateOf(false) }
    var showFilters by rememberSaveable { mutableStateOf(false) }
    val listState = rememberLazyGridState()
    LaunchedEffect(filter) { listState.scrollToItem(0) }
    // Scrolling the list puts the on-screen keyboard away so the results are visible.
    val focus = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    LaunchedEffect(listState.isScrollInProgress) {
        if (listState.isScrollInProgress) { keyboard?.hide(); focus.clearFocus() }
    }
    val openCourseLesson: (Lesson) -> Unit = { lesson ->
        keyboard?.hide(); focus.clearFocus()
        onOpenLesson(lesson)
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("Piano Link", fontWeight = FontWeight.SemiBold)
                        Text(
                            when {
                                all.isEmpty() -> "Đang tải thư viện…"
                                filter.favoritesOnly && favoriteLessonsInFilter.isNotEmpty() -> {
                                    if (visible.isEmpty()) "${favoriteLessonsInFilter.size} bài tập yêu thích"
                                    else "${visible.size} bản nhạc · ${favoriteLessonsInFilter.size} bài tập"
                                }
                                matchingLessons.isNotEmpty() -> "${visible.size} bản nhạc · ${matchingLessons.size} bài học"
                                visible.size != all.size -> "Đang hiện ${visible.size} / ${all.size} bản nhạc"
                                else -> "${all.size} bản nhạc · phát trên Roland FP-30"
                            },
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                },
                actions = {
                    ConnectionChip(connection, onConnect, onCancel = vm::cancelScan)
                    // Wide screens have room for the label; phones get the icon.
                    val roomy = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.width.toDp() >= 600.dp }
                    if (roomy) {
                        FilledTonalButton(onClick = onLearn, contentPadding = PaddingValues(horizontal = 14.dp), modifier = Modifier.padding(start = 8.dp)) {
                            Icon(Icons.Rounded.School, null, Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Học đàn", maxLines = 1)
                        }
                    } else {
                        IconButton(onClick = onLearn) { Icon(Icons.Rounded.School, "Học đàn") }
                    }
                    IconButton(onClick = onLive) { Icon(Icons.Rounded.Piano, "Đàn trực tiếp") }
                    Box {
                        IconButton(onClick = { menu = true }) { Icon(Icons.Rounded.MoreVert, "Thêm") }
                        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                            DropdownMenuItem(
                                text = { Text("Nhập file MIDI vào Nhạc của tôi") },
                                leadingIcon = { Icon(Icons.Rounded.FolderOpen, null) },
                                onClick = { menu = false; onOpenFile() },
                            )
                            DropdownMenuItem(
                                text = { Text("Nguồn nhạc và bản quyền") },
                                leadingIcon = { Icon(Icons.Rounded.Info, null) },
                                onClick = { menu = false; onAbout() },
                            )
                        }
                    }
                },
            )
        },
        bottomBar = { if (player.loaded != null || player.loadingId != null) MiniPlayer(vm, connection, onConnect, vm::cancelScan, onShowPlayer) },
    ) { padding ->
        BoxWithConstraints(Modifier.padding(padding).fillMaxSize()) {
            // Tablets and landscape: search and the filter controls share one row, pieces in two columns.
            val wide = maxWidth >= 720.dp
            val wideCards = maxWidth >= 600.dp
            val columns = if (maxWidth >= 900.dp) 2 else 1
            Column(Modifier.fillMaxSize()) {
                if (wide) {
                    Row(Modifier.fillMaxWidth().padding(end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        SearchField(
                            query = filter.query,
                            onChange = { q -> vm.updateFilter { it.copy(query = q) } },
                            modifier = Modifier.weight(1f).padding(start = 16.dp, end = 8.dp, top = 4.dp, bottom = 4.dp),
                        )
                        FilterControls(filter, vm, sortMenu, { sortMenu = it }) { showFilters = true }
                    }
                } else {
                    SearchField(
                        query = filter.query,
                        onChange = { q -> vm.updateFilter { it.copy(query = q) } },
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                    )
                }
                MoodRow(all, filter, vm)
                ComposerRow(all, filter, vm)
                if (!wide) {
                    Row(Modifier.fillMaxWidth().padding(start = 12.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        FilterControls(filter, vm, sortMenu, { sortMenu = it }) { showFilters = true }
                    }
                }
                catalogError?.let { ErrorBanner(it) }
                if (all.isNotEmpty() && visible.isEmpty() && !hasCourseResults) {
                    EmptyResult { vm.updateFilter { LibraryFilter(sort = it.sort) } }
                }
                if (visible.isNotEmpty() && (filter.activeCount > 0 || filter.query.isNotBlank())) {
                    val title = queueTitle(filter)
                    PlayAllBar(title, visible.size,
                        onPlay = { onPlayAll(visible, false, title) },
                        onShuffle = { onPlayAll(visible, true, title) })
                }
                val currentId = player.loaded?.piece?.id ?: player.loadingId
                LazyVerticalGrid(
                    columns = GridCells.Fixed(columns),
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(bottom = 16.dp),
                ) {
                    if (isDefaultLibraryView && allFavoriteLessons.isNotEmpty()) {
                        item(key = "section:favorite_lessons_home", span = { GridItemSpan(maxLineSpan) }) {
                            FavoriteLessonsStrip(
                                lessons = allFavoriteLessons,
                                stars = stars,
                                wide = wideCards,
                                onOpenLesson = openCourseLesson,
                                onToggleFavorite = vm::togglePinLesson,
                                onLearn = {
                                    keyboard?.hide(); focus.clearFocus()
                                    onLearn()
                                },
                            )
                        }
                    }
                    if (favoriteLessonsInFilter.isNotEmpty()) {
                        item(key = "section:favorite_lessons_filter", span = { GridItemSpan(maxLineSpan) }) {
                            FavoriteCourseSection(
                                lessons = favoriteLessonsInFilter,
                                stars = stars,
                                onOpenLesson = openCourseLesson,
                                onToggleFavorite = vm::togglePinLesson,
                                onOpenLearnFavorites = {
                                    keyboard?.hide(); focus.clearFocus()
                                    onLearnFavorites(filter.query)
                                },
                            )
                        }
                        if (visible.isNotEmpty()) {
                            item(key = "section:favorite_pieces_header", span = { GridItemSpan(maxLineSpan) }) {
                                FavoriteLibraryHeader(visible.size)
                            }
                        }
                    }
                    if (matchingLessons.isNotEmpty()) {
                        item(key = "section:learn_matches", span = { GridItemSpan(maxLineSpan) }) {
                            CourseMatchesCard(
                                matches = matchingLessons,
                                pinnedSet = pinnedSet,
                                stars = stars,
                                onOpenLesson = openCourseLesson,
                                onToggleFavorite = vm::togglePinLesson,
                                onSeeAll = {
                                    keyboard?.hide(); focus.clearFocus()
                                    onLearnWithQuery(filter.query)
                                },
                            )
                        }
                    }
                    if (all.isNotEmpty() && visible.isEmpty() && matchingLessons.isNotEmpty()) {
                        item(key = "section:library_empty", span = { GridItemSpan(maxLineSpan) }) {
                            LibraryEmptyWithLessons { vm.updateFilter { LibraryFilter(sort = it.sort) } }
                        }
                    }
                    if (filter.sort == SortOrder.COMPOSER) {
                        visible.groupBy { it.composer }.forEach { (composer, pieces) ->
                            stickyHeader(key = "h:$composer") { ComposerHeader(composer, pieces.size) }
                            gridItems(pieces, key = { it.id }) { piece ->
                                PieceRow(piece, piece.id in favorites, piece.id == currentId, showComposer = false,
                                    onClick = { onOpen(piece) }, onFavorite = { vm.toggleFavorite(piece.id) })
                            }
                        }
                    } else {
                        gridItems(visible, key = { it.id }) { piece ->
                            PieceRow(piece, piece.id in favorites, piece.id == currentId, showComposer = true,
                                onClick = { onOpen(piece) }, onFavorite = { vm.toggleFavorite(piece.id) })
                        }
                    }
                }
            }
        }
    }

    if (showFilters) FilterSheet(all, filter, visible.size, favoriteLessonsInFilter.size, vm) { showFilters = false }
}

/** Bộ lọc, Có sheet, Yêu thích and the sort menu; laid out inside the caller's Row. */
@Composable
private fun androidx.compose.foundation.layout.RowScope.FilterControls(
    filter: LibraryFilter,
    vm: PianoViewModel,
    sortMenu: Boolean,
    setSortMenu: (Boolean) -> Unit,
    onFilters: () -> Unit,
) {
    // The count sits inside the label: a badge on the chip edge gets clipped by the scrolling rows.
    FilterChip(
        selected = filter.activeCount > 0,
        onClick = onFilters,
        label = { Text(if (filter.activeCount > 0) "Bộ lọc · ${filter.activeCount}" else "Bộ lọc") },
        leadingIcon = { Icon(Icons.Rounded.FilterList, null, Modifier.size(FilterChipDefaults.IconSize)) },
    )
    Spacer(Modifier.width(8.dp))
    FilterChip(
        selected = filter.sheetOnly,
        onClick = { vm.updateFilter { it.copy(sheetOnly = !it.sheetOnly) } },
        label = { Text("Có sheet") },
    )
    Spacer(Modifier.width(8.dp))
    FilterChip(
        selected = filter.favoritesOnly,
        onClick = { vm.updateFilter { it.copy(favoritesOnly = !it.favoritesOnly) } },
        label = { Text("Yêu thích") },
        leadingIcon = { Icon(Icons.Rounded.Favorite, null, Modifier.size(16.dp)) },
    )
    Spacer(Modifier.weight(1f).widthIn(min = 8.dp))
    Box {
        TextButton(onClick = { setSortMenu(true) }) {
            Icon(Icons.AutoMirrored.Rounded.Sort, null, Modifier.size(18.dp))
            Spacer(Modifier.width(4.dp))
            Text(filter.sort.label, maxLines = 1)
        }
        DropdownMenu(expanded = sortMenu, onDismissRequest = { setSortMenu(false) }) {
            SortOrder.entries.forEach { order ->
                DropdownMenuItem(
                    text = { Text(order.label) },
                    leadingIcon = { if (order == filter.sort) Icon(Icons.Rounded.Check, null) },
                    onClick = { setSortMenu(false); vm.updateFilter { it.copy(sort = order) } },
                )
            }
        }
    }
}

/** Compact one-line search box (44 dp); the placeholder never wraps. */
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
    Surface(shape = RoundedCornerShape(22.dp), color = colors.surfaceContainerHigh, modifier = modifier.height(44.dp)) {
        Row(Modifier.padding(start = 14.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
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
            if (query.isNotEmpty()) IconButton(onClick = { onChange("") }, Modifier.size(44.dp)) {
                Icon(Icons.Rounded.Close, "Xóa tìm kiếm", Modifier.size(20.dp))
            }
        }
    }
}

@Composable
private fun MoodRow(all: List<Piece>, filter: LibraryFilter, vm: PianoViewModel) {
    val collections = remember(all) { LibraryCollection.entries.filter { c -> c != LibraryCollection.CLASSICAL && all.any { it.collection == c } } }
    val moods = remember(all) { Mood.entries.filter { m -> m != Mood.FILM && all.any { m in it.moods } } }
    LazyRow(
        contentPadding = PaddingValues(horizontal = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(collections, key = { "c:" + it.key }) { c ->
            val selected = c in filter.collections
            FilterChip(
                selected = selected,
                onClick = { vm.updateFilter { it.copy(collections = it.collections.toggle(c, !selected)) } },
                label = { Text("${c.label} · ${all.count { it.collection == c }}") },
                leadingIcon = { Icon(c.icon(), null, Modifier.size(16.dp)) },
            )
        }
        items(moods, key = { "m:" + it.key }) { m ->
            val selected = m in filter.moods
            FilterChip(
                selected = selected,
                onClick = { vm.updateFilter { it.copy(moods = it.moods.toggle(m, !selected)) } },
                label = { Text(m.label) },
            )
        }
    }
}

private fun LibraryCollection.icon() = when (this) {
    LibraryCollection.FILM -> Icons.Rounded.Movie
    LibraryCollection.VIETNAM -> Icons.Rounded.MusicNote
    LibraryCollection.MODERN -> Icons.Rounded.Spa
    LibraryCollection.MINE -> Icons.Rounded.FolderOpen
    LibraryCollection.CLASSICAL -> Icons.Rounded.LibraryMusic
}

@Composable
private fun ComposerRow(all: List<Piece>, filter: LibraryFilter, vm: PianoViewModel) {
    val counts = remember(all) { all.groupingBy { it.composer }.eachCount().entries.sortedByDescending { it.value } }
    LazyRow(
        contentPadding = PaddingValues(horizontal = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item {
            FilterChip(
                selected = filter.composers.isEmpty(),
                onClick = { vm.updateFilter { it.copy(composers = emptySet()) } },
                label = { Text("Tất cả") },
            )
        }
        items(counts, key = { it.key }) { (composer, count) ->
            val selected = composer in filter.composers
            FilterChip(
                selected = selected,
                onClick = { vm.updateFilter { it.copy(composers = if (selected) it.composers - composer else it.composers + composer) } },
                label = { Text("$composer · $count") },
            )
        }
    }
}

@Composable
fun ConnectionChip(connection: ConnectionState, onConnect: () -> Unit, onCancel: () -> Unit = {}) {
    val (icon, label) = when {
        connection.ready -> Icons.Rounded.BluetoothConnected to "FP-30"
        connection.scanning -> Icons.Rounded.Bluetooth to "Đang quét"
        connection.connecting -> Icons.Rounded.Bluetooth to "Đang nối"
        else -> Icons.Rounded.BluetoothDisabled to "Chưa nối"
    }
    val color = when {
        connection.ready -> MaterialTheme.colorScheme.primary
        connection.connecting || connection.scanning -> MaterialTheme.colorScheme.onSurfaceVariant
        else -> MaterialTheme.colorScheme.error
    }
    AssistChip(
        onClick = {
            when {
                connection.ready -> Unit
                connection.scanning -> onCancel()
                !connection.connecting -> onConnect()
            }
        },
        label = { Text(label, maxLines = 1) },
        leadingIcon = {
            if (connection.connecting || connection.scanning) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
            else Icon(icon, null, Modifier.size(AssistChipDefaults.IconSize), tint = color)
        },
        modifier = Modifier.semantics { contentDescription = "Kết nối: ${connection.text}" },
    )
}

@Composable
private fun ComposerHeader(composer: String, count: Int) {
    Surface(color = MaterialTheme.colorScheme.surface, modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(composer, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.width(8.dp))
            Text("$count bản", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun PieceRow(
    piece: Piece,
    favorite: Boolean,
    current: Boolean,
    showComposer: Boolean,
    onClick: () -> Unit,
    onFavorite: () -> Unit,
) {
    ListItem(
        modifier = Modifier.clickable(onClick = onClick),
        colors = if (current) ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.secondaryContainer)
        else ListItemDefaults.colors(),
        leadingContent = {
            Box(
                Modifier.size(44.dp).clip(CircleShape).background(
                    if (piece.hasSheet) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.tertiaryContainer,
                ),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    composerInitials(piece.composer),
                    style = MaterialTheme.typography.labelLarge,
                    color = if (piece.hasSheet) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onTertiaryContainer,
                )
            }
        },
        overlineContent = if (showComposer) ({ Text(piece.composerLine, maxLines = 1, overflow = TextOverflow.Ellipsis) }) else null,
        headlineContent = { Text(piece.title, maxLines = 2, overflow = TextOverflow.Ellipsis) },
        supportingContent = {
            Column {
                val sub = piece.subtitle()
                if (sub.isNotEmpty()) Text(sub, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Tag(if (piece.hasSheet) "Sheet" else "MIDI", strong = piece.hasSheet)
                    if (piece.collection != LibraryCollection.CLASSICAL) Tag(piece.collection.label)
                    piece.moods.firstOrNull { it != Mood.FILM }?.let { Tag(it.label) }
                    if (piece.density != Density.UNKNOWN) Tag("Nốt ${piece.density.label.lowercase()}")
                    Text(piece.metaLine(), style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        },
        trailingContent = {
            IconButton(onClick = onFavorite) {
                Icon(
                    if (favorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                    if (favorite) "Bỏ yêu thích" else "Yêu thích",
                    tint = if (favorite) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
    )
}

@Composable
fun Tag(text: String, strong: Boolean = false) {
    Surface(
        shape = RoundedCornerShape(6.dp),
        color = if (strong) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
    ) {
        Text(
            text,
            Modifier.padding(horizontal = 6.dp, vertical = 1.dp),
            style = MaterialTheme.typography.labelSmall,
            color = if (strong) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun MiniPlayer(
    vm: PianoViewModel,
    connection: ConnectionState,
    onConnect: () -> Unit,
    onCancelScan: () -> Unit,
    onShowPlayer: () -> Unit,
) {
    val player by vm.player.collectAsStateWithLifecycle()
    val live by vm.live.collectAsStateWithLifecycle()
    val loaded = player.loaded
    Surface(tonalElevation = 3.dp, shadowElevation = 6.dp, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.navigationBarsPadding()) {
            val duration = loaded?.durationUs ?: 0
            if (duration > 0) {
                LinearProgressIndicator(
                    progress = { (live.positionUs.toFloat() / duration).coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth().height(2.dp),
                    drawStopIndicator = {},
                )
            } else LinearProgressIndicator(Modifier.fillMaxWidth().height(2.dp))
            Row(
                Modifier.fillMaxWidth().clickable(onClick = onShowPlayer).padding(start = 16.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(loaded?.piece?.title ?: "Đang mở…", maxLines = 1, overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.titleSmall)
                    Text(
                        loaded?.let { "${it.piece.composerLine} · ${formatClock(live.positionUs)} / ${formatClock(it.durationUs)}" } ?: "",
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                // Without the piano there is nothing to play on: offer the connection instead of a dead Play button.
                if (!connection.ready && player.mode != TransportMode.PLAYING) {
                    if (connection.scanning) {
                        TextButton(onClick = onCancelScan) { Text("Hủy quét") }
                    } else {
                        TextButton(onClick = onConnect, enabled = !connection.connecting) {
                            Text(if (connection.connecting) "Đang nối" else "Kết nối")
                        }
                    }
                } else {
                    IconButton(onClick = vm::playPause, enabled = loaded != null) {
                        if (player.mode == TransportMode.PLAYING) Icon(Icons.Rounded.Pause, "Tạm dừng")
                        else Icon(Icons.Rounded.PlayArrow, "Phát")
                    }
                }
            }
        }
    }
}

@Composable
private fun ErrorBanner(text: String) {
    Surface(color = MaterialTheme.colorScheme.errorContainer, modifier = Modifier.fillMaxWidth().padding(16.dp),
        shape = RoundedCornerShape(12.dp)) {
        Text(text, Modifier.padding(12.dp), color = MaterialTheme.colorScheme.onErrorContainer)
    }
}

/** Name of the filtered list, as the player and the notification show it ("Thư giãn · 3/42"). */
private fun queueTitle(f: LibraryFilter): String {
    val parts = f.collections.map { it.label } + f.moods.map { it.label } + f.composers.toList()
    return when {
        parts.isNotEmpty() -> parts.take(2).joinToString(", ") + if (parts.size > 2) " +${parts.size - 2}" else ""
        f.favoritesOnly -> "Yêu thích"
        f.query.isNotBlank() -> "\u201c${f.query.trim()}\u201d"
        else -> "Bộ lọc"
    }
}

/** "Thư giãn · 42 bài" with Phát tất cả and Ngẫu nhiên (a shuffle never repeats a piece). */
@Composable
private fun PlayAllBar(title: String, count: Int, onPlay: () -> Unit, onShuffle: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(start = 16.dp, end = 12.dp, top = 2.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text("$count bài", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        val pad = PaddingValues(horizontal = 14.dp)
        FilledTonalButton(onClick = onPlay, contentPadding = pad, modifier = Modifier.height(40.dp)) {
            Icon(Icons.Rounded.PlayArrow, null, Modifier.size(ButtonDefaults.IconSize))
            Spacer(Modifier.width(6.dp))
            Text("Phát tất cả", maxLines = 1)
        }
        Spacer(Modifier.width(8.dp))
        OutlinedButton(onClick = onShuffle, contentPadding = pad, modifier = Modifier.height(40.dp)) {
            Icon(Icons.Rounded.Shuffle, null, Modifier.size(ButtonDefaults.IconSize))
            Spacer(Modifier.width(6.dp))
            Text("Ngẫu nhiên", maxLines = 1)
        }
    }
}

private const val MAX_LIBRARY_LESSON_PREVIEW = 5

/** Compact strip of favorite course lessons shown at the top of the default Library screen. */
@Composable
private fun FavoriteLessonsStrip(
    lessons: List<LessonEntry>,
    stars: Map<String, Int>,
    wide: Boolean,
    onOpenLesson: (Lesson) -> Unit,
    onToggleFavorite: (String) -> Unit,
    onLearn: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val cardWidth = if (wide) 256.dp else 232.dp
    Column(Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 8.dp)) {
        Row(
            Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Rounded.Favorite, null, Modifier.size(18.dp), tint = colors.error)
            Spacer(Modifier.width(8.dp))
            Text(
                "Bài tập yêu thích",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = colors.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = onLearn, contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)) {
                Icon(Icons.Rounded.School, null, Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("Học đàn", maxLines = 1)
            }
        }
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            items(lessons, key = { "fav_home:${it.lesson.id}" }) { entry ->
                val earned = stars[entry.lesson.id] ?: 0
                val shape = RoundedCornerShape(16.dp)
                Surface(
                    modifier = Modifier
                        .width(cardWidth)
                        .clip(shape)
                        .border(1.dp, colors.primary.copy(alpha = 0.25f), shape)
                        .clickable { onOpenLesson(entry.lesson) },
                    shape = shape,
                    color = colors.surfaceContainerHigh,
                ) {
                    Column(Modifier.padding(start = 12.dp, top = 4.dp, end = 2.dp, bottom = 10.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Tag("Chặng ${entry.stageIndex} · Bài ${entry.number}", strong = true)
                            Spacer(Modifier.weight(1f))
                            if (earned > 0) Stars(earned, Modifier.padding(end = 2.dp), size = 13.dp)
                            LessonFavoriteButton(
                                favorite = true,
                                onClick = { onToggleFavorite(entry.lesson.id) },
                                lessonTitle = entry.lesson.title,
                                iconSize = 20.dp,
                            )
                        }
                        Text(
                            entry.lesson.title,
                            style = MaterialTheme.typography.titleSmall,
                            maxLines = 2,
                            minLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(end = 10.dp),
                        )
                        Text(
                            "${entry.stage.title} · ${entry.lesson.metaLine()}",
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(top = 4.dp, end = 10.dp),
                        )
                    }
                }
            }
        }
    }
}

/** Favorite course lessons surfaced inside the Library "Yêu thích" filter. */
@Composable
private fun FavoriteCourseSection(
    lessons: List<LessonEntry>,
    stars: Map<String, Int>,
    onOpenLesson: (Lesson) -> Unit,
    onToggleFavorite: (String) -> Unit,
    onOpenLearnFavorites: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(16.dp)
    Surface(
        shape = shape,
        color = colors.surfaceContainerHigh,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp)
            .border(1.dp, colors.primary.copy(alpha = 0.25f), shape),
    ) {
        Column(Modifier.padding(start = 12.dp, end = 6.dp, top = 10.dp, bottom = 6.dp)) {
            Row(
                Modifier.fillMaxWidth().padding(end = 6.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(Icons.Rounded.Favorite, null, Modifier.size(18.dp), tint = colors.error)
                Text(
                    "Bài tập yêu thích (Học đàn)",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.primary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Tag("${lessons.size} bài", strong = true)
                TextButton(onClick = onOpenLearnFavorites, contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)) {
                    Text("Học đàn", maxLines = 1)
                }
            }
            lessons.forEach { entry ->
                LessonMatchRow(
                    entry = entry,
                    stars = stars[entry.lesson.id] ?: 0,
                    favorite = true,
                    onOpen = { onOpenLesson(entry.lesson) },
                    onToggleFavorite = { onToggleFavorite(entry.lesson.id) },
                )
            }
        }
    }
}

@Composable
private fun FavoriteLibraryHeader(count: Int) {
    Row(
        Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(Icons.Rounded.LibraryMusic, null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(
            "Bản nhạc yêu thích (Thư viện)",
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
        Text(
            "$count bản",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** Matching course lessons surfaced inside Library search so learners can jump straight in. */
@Composable
private fun CourseMatchesCard(
    matches: List<LessonEntry>,
    pinnedSet: Set<String>,
    stars: Map<String, Int>,
    onOpenLesson: (Lesson) -> Unit,
    onToggleFavorite: (String) -> Unit,
    onSeeAll: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(16.dp)
    Surface(
        shape = shape,
        color = colors.surfaceContainerHigh,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp)
            .border(1.dp, colors.primary.copy(alpha = 0.25f), shape),
    ) {
        Column(Modifier.padding(start = 12.dp, end = 6.dp, top = 10.dp, bottom = 6.dp)) {
            Row(
                Modifier.fillMaxWidth().padding(end = 6.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(Icons.Rounded.School, null, Modifier.size(18.dp), tint = colors.primary)
                Text(
                    "Trong Khóa học (Học đàn)",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.primary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Tag("${matches.size} bài", strong = true)
                if (matches.size <= MAX_LIBRARY_LESSON_PREVIEW) {
                    TextButton(onClick = onSeeAll, contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)) {
                        Text("Mở Học đàn", maxLines = 1)
                    }
                }
            }
            matches.take(MAX_LIBRARY_LESSON_PREVIEW).forEach { entry ->
                LessonMatchRow(
                    entry = entry,
                    stars = stars[entry.lesson.id] ?: 0,
                    favorite = entry.lesson.id in pinnedSet,
                    onOpen = { onOpenLesson(entry.lesson) },
                    onToggleFavorite = { onToggleFavorite(entry.lesson.id) },
                )
            }
            if (matches.size > MAX_LIBRARY_LESSON_PREVIEW) {
                HorizontalDivider(Modifier.padding(top = 4.dp, end = 6.dp), color = colors.outlineVariant.copy(alpha = 0.5f))
                TextButton(onClick = onSeeAll, modifier = Modifier.fillMaxWidth().padding(end = 6.dp)) {
                    Text("Xem tất cả ${matches.size} bài trong Học đàn")
                }
            }
        }
    }
}

/** Compact course lesson row with direct open and favorite toggle. */
@Composable
private fun LessonMatchRow(
    entry: LessonEntry,
    stars: Int,
    favorite: Boolean,
    onOpen: () -> Unit,
    onToggleFavorite: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val learnt = Curriculum.learnt(stars)
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onOpen)
            .padding(start = 6.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(30.dp)
                .background(if (learnt) colors.primary else colors.surfaceContainerHighest, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            when {
                learnt -> Icon(Icons.Rounded.Check, "Đã đạt", Modifier.size(16.dp), tint = colors.onPrimary)
                entry.lesson.isLibraryPiece -> Icon(Icons.Rounded.LibraryMusic, null, Modifier.size(15.dp), tint = colors.onSurfaceVariant)
                else -> Text("${entry.number}", style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant)
            }
        }
        Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
            Text(
                entry.lesson.title,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                "${entry.stageLabel} · ${entry.lesson.metaLine()}",
                style = MaterialTheme.typography.labelSmall,
                color = colors.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (stars > 0) Stars(stars, Modifier.padding(end = 2.dp), size = 14.dp)
        LessonFavoriteButton(
            favorite = favorite,
            onClick = onToggleFavorite,
            lessonTitle = entry.lesson.title,
            iconSize = 20.dp,
        )
    }
}

@Composable
private fun LibraryEmptyWithLessons(onClear: () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text("Không có bản nhạc nào khớp trong Thư viện.", style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        TextButton(onClick = onClear) { Text("Xóa tìm kiếm và bộ lọc") }
    }
}

@Composable
private fun EmptyResult(onClear: () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text("Không có bản nhạc nào khớp.", style = MaterialTheme.typography.bodyLarge)
        Spacer(Modifier.height(8.dp))
        TextButton(onClick = onClear) { Text("Xóa tìm kiếm và bộ lọc") }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun FilterSheet(
    all: List<Piece>,
    filter: LibraryFilter,
    visibleCount: Int,
    lessonCount: Int,
    vm: PianoViewModel,
    onDismiss: () -> Unit,
) {
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val composers = remember(all) { all.groupingBy { it.composer }.eachCount().entries.sortedByDescending { it.value } }
    val licenses = remember(all) { all.groupingBy { it.license }.eachCount().entries.sortedByDescending { it.value } }
    val modes = remember(all) { all.groupingBy { it.mode ?: "unknown" }.eachCount() }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = state) {
        Text("Bộ lọc", style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(horizontal = 20.dp))
        // The sections scroll; the actions below stay on screen.
        Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 8.dp)) {
            Section("Bộ sưu tập") {
                LibraryCollection.entries.forEach { c ->
                    val n = all.count { it.collection == c }
                    if (n > 0) Toggle("${c.label} · $n", c in filter.collections) { on -> vm.updateFilter { it.copy(collections = it.collections.toggle(c, on)) } }
                }
            }
            Section("Tâm trạng") {
                Mood.entries.forEach { m ->
                    val n = all.count { m in it.moods }
                    if (n > 0) Toggle("${m.label} · $n", m in filter.moods) { on -> vm.updateFilter { it.copy(moods = it.moods.toggle(m, on)) } }
                }
            }
            Section("Nhà soạn nhạc") {
                composers.forEach { (c, n) ->
                    Toggle("$c · $n", c in filter.composers) { on -> vm.updateFilter { it.copy(composers = it.composers.toggle(c, on)) } }
                }
            }
            Section("Giọng") {
                listOf("major" to "Trưởng", "minor" to "Thứ", "unknown" to "Chưa rõ").forEach { (m, label) ->
                    val n = modes[m] ?: 0
                    if (n > 0) Toggle("$label · $n", m in filter.modes) { on -> vm.updateFilter { it.copy(modes = it.modes.toggle(m, on)) } }
                }
            }
            Section("Độ dài") {
                DurationBucket.entries.forEach { b ->
                    val n = all.count { it.durationMs in b.range }
                    Toggle("${b.label} · $n", b in filter.durations) { on -> vm.updateFilter { it.copy(durations = it.durations.toggle(b, on)) } }
                }
            }
            Section("Mật độ nốt (đỉnh nốt/giây)") {
                Density.entries.forEach { d ->
                    val n = all.count { it.density == d }
                    if (n > 0) Toggle("${d.label} · $n", d in filter.densities) { on -> vm.updateFilter { it.copy(densities = it.densities.toggle(d, on)) } }
                }
            }
            Section("Giấy phép") {
                licenses.forEach { (l, n) ->
                    Toggle("$l · $n", l in filter.licenses) { on -> vm.updateFilter { it.copy(licenses = it.licenses.toggle(l, on)) } }
                }
            }
        }
        HorizontalDivider()
        Row(
            Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 20.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.End,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TextButton(
                onClick = { vm.updateFilter { LibraryFilter(query = it.query, sort = it.sort) } },
                enabled = filter.activeCount > 0,
            ) { Text("Xóa bộ lọc") }
            Spacer(Modifier.width(8.dp))
            Button(onClick = onDismiss) {
                Text(
                    when {
                        visibleCount == 0 && lessonCount > 0 -> "Xem $lessonCount bài tập"
                        lessonCount > 0 -> "Xem $visibleCount bản · $lessonCount bài tập"
                        else -> "Xem $visibleCount bản"
                    },
                    maxLines = 1,
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Section(title: String, content: @Composable () -> Unit) {
    Text(title, style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 16.dp, bottom = 4.dp))
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { content() }
}

@Composable
private fun Toggle(label: String, selected: Boolean, onChange: (Boolean) -> Unit) {
    FilterChip(
        selected = selected,
        onClick = { onChange(!selected) },
        label = { Text(label) },
        leadingIcon = if (selected) ({ Icon(Icons.Rounded.Check, null, Modifier.size(16.dp)) }) else null,
    )
}

private fun <T> Set<T>.toggle(value: T, on: Boolean): Set<T> = if (on) this + value else this - value
