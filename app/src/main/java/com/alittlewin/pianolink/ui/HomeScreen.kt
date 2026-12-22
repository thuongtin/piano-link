package com.alittlewin.pianolink.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.School
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.alittlewin.pianolink.app.PianoViewModel
import com.alittlewin.pianolink.learn.Curriculum
import com.alittlewin.pianolink.learn.LearnFilter
import com.alittlewin.pianolink.learn.Lesson
import com.alittlewin.pianolink.library.LibraryFilter
import com.alittlewin.pianolink.library.Piece
import com.alittlewin.pianolink.library.SortOrder
import kotlinx.coroutines.flow.drop

private const val HOME_ROWS = 6

/** Where the app opens: pick up the last piece, the next lesson or the metronome, then favourites and recents. */
@Composable
fun HomeScreen(
    vm: PianoViewModel,
    onPiano: () -> Unit,
    onSettings: () -> Unit,
    onOpen: (Piece) -> Unit,
    onOpenLesson: (Lesson) -> Unit,
    onRhythm: () -> Unit,
    onLibrary: ((LibraryFilter) -> LibraryFilter) -> Unit,
    onLearn: () -> Unit,
    onLearnFavorites: () -> Unit,
) {
    val connection by vm.connection.collectAsStateWithLifecycle()
    val pieces by vm.pieces.collectAsStateWithLifecycle()
    val recent by vm.recent.collectAsStateWithLifecycle()
    val favorites by vm.favorites.collectAsStateWithLifecycle()
    val entries by vm.lessonEntries.collectAsStateWithLifecycle()
    val pinned by vm.pinnedLessons.collectAsStateWithLifecycle()
    val stars by vm.stars.collectAsStateWithLifecycle()
    val catalogError by vm.catalogError.collectAsStateWithLifecycle()
    val player by vm.player.collectAsStateWithLifecycle()
    val byId = remember(pieces) { pieces.associateBy { it.id } }
    val recentPieces = remember(byId, recent) { recent.mapNotNull(byId::get) }
    // Favourites follow what was played lately, then the library's order.
    val favoritePieces = remember(pieces, favorites, recent) {
        LibraryFilter(favoritesOnly = true, sort = SortOrder.RECENT).apply(pieces, favorites, recent)
    }
    val favoriteLessons = remember(entries, pinned) { LearnFilter.favorites(entries, pinned) }
    var showLessons by rememberSaveable { mutableStateOf<Boolean?>(null) }
    val lessonsShown = showLessons ?: (favoritePieces.isEmpty() && favoriteLessons.isNotEmpty())
    val size = windowSize()
    val columns = if (size.width >= 720.dp) 2 else 1
    val currentId = player.loaded?.piece?.id ?: player.loadingId
    val full: LazyGridItemSpanScope.() -> GridItemSpan = { GridItemSpan(maxLineSpan) }

    Column(Modifier.fillMaxSize()) {
        ScreenHeader("Piano Link") { HeaderActions(connection, onPiano, onSettings) }
        LazyVerticalGrid(
            columns = GridCells.Fixed(columns),
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = size.margin, end = size.margin, top = 8.dp, bottom = 24.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            catalogError?.let { error ->
                item(key = "error", span = full) {
                    ErrorCard(error, Modifier.padding(bottom = 12.dp)) { TextButton(onClick = vm::loadLibrary) { Text("Thử lại") } }
                }
            }
            item(key = "tasks", span = full) {
                TaskCards(vm, size, recentPieces.firstOrNull(), pieces.isEmpty() && catalogError == null, onOpen, onOpenLesson, onRhythm,
                    onBrowse = { onLibrary { it.copy(favoritesOnly = false, recentOnly = false) } }, onLearn)
            }
            item(key = "favorites", span = full) {
                SectionTitle("Yêu thích", Modifier.padding(top = 16.dp)) {
                    val hasMore = if (lessonsShown) favoriteLessons.isNotEmpty() else favoritePieces.isNotEmpty()
                    if (hasMore) TextButton(onClick = {
                        if (lessonsShown) onLearnFavorites() else onLibrary { LibraryFilter(favoritesOnly = true, sort = it.sort) }
                    }) { Text("Xem tất cả") }
                }
            }
            item(key = "favorites-kind", span = full) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(bottom = 4.dp)) {
                    FilterChip(!lessonsShown, { showLessons = false }, { Text("Bản nhạc · ${favoritePieces.size}") })
                    FilterChip(lessonsShown, { showLessons = true }, { Text("Bài học · ${favoriteLessons.size}") })
                }
            }
            if (lessonsShown) {
                gridItems(favoriteLessons.take(HOME_ROWS), key = { "fl:" + it.lesson.id }) { e ->
                    LessonRow(e, stars[e.lesson.id] ?: 0, true, { onOpenLesson(e.lesson) }, { vm.togglePinLesson(e.lesson.id) })
                }
            } else {
                gridItems(favoritePieces.take(HOME_ROWS), key = { "f:" + it.id }) { p ->
                    PieceRow(p, true, p.id == currentId, { onOpen(p) }, { vm.toggleFavorite(p.id) })
                }
            }
            if (if (lessonsShown) favoriteLessons.isEmpty() else favoritePieces.isEmpty()) item(key = "favorites-hint", span = full) {
                Hint(if (lessonsShown) "Chưa có bài học yêu thích. Bấm hình trái tim ở một bài học để ghim vào đây."
                else "Chưa có bản nhạc yêu thích. Bấm hình trái tim ở một bản nhạc để ghim vào đây.")
            }
            // The first card already shows the latest piece.
            val earlier = recentPieces.drop(1)
            if (earlier.isNotEmpty()) {
                item(key = "recent", span = full) {
                    SectionTitle("Mở gần đây", Modifier.padding(top = 16.dp)) {
                        TextButton(onClick = { onLibrary { LibraryFilter(recentOnly = true, sort = it.sort) } }) { Text("Xem tất cả") }
                    }
                }
                gridItems(earlier.take(HOME_ROWS), key = { "r:" + it.id }) { p ->
                    PieceRow(p, p.id in favorites, p.id == currentId, { onOpen(p) }, { vm.toggleFavorite(p.id) })
                }
            }
        }
    }
}

@Composable
private fun Hint(text: String) = Text(text, Modifier.padding(vertical = 12.dp), style = MaterialTheme.typography.bodyMedium,
    color = MaterialTheme.colorScheme.onSurfaceVariant)

@Composable
private fun TaskCards(
    vm: PianoViewModel,
    size: WindowSize,
    last: Piece?,
    loading: Boolean,
    onOpen: (Piece) -> Unit,
    onOpenLesson: (Lesson) -> Unit,
    onRhythm: () -> Unit,
    onBrowse: () -> Unit,
    onLearn: () -> Unit,
) {
    val stages by vm.stages.collectAsStateWithLifecycle()
    val stars by vm.stars.collectAsStateWithLifecycle()
    val rhythm by vm.rhythmPractice.settings.collectAsStateWithLifecycle()
    val next = remember(stages, stars) { Curriculum.nextUp(stages, stars)?.let { Curriculum.find(stages, it.id) } }
    val total = stages.sumOf { it.lessons.size }
    val learnt = stages.sumOf { s -> s.lessons.count { Curriculum.learnt(stars[it.id] ?: 0) } }

    val play = @Composable { m: Modifier ->
        if (last != null) {
            val at = vm.prefs.position(last.id)
            TaskCard("Chơi tiếp", last.title,
                listOfNotNull(last.composerLine, if (at > 0) "đang ở ${formatClock(at)}" else last.metaLine().takeIf { it.isNotEmpty() }).joinToString(" · "),
                Icons.Rounded.PlayArrow, m, strong = true,
                progress = if (at > 0 && last.durationMs > 0) (at / 1000f / last.durationMs).coerceIn(0f, 1f) else null) { onOpen(last) }
        } else TaskCard("Bắt đầu", if (loading) "Đang tải thư viện…" else "Chọn bản nhạc đầu tiên",
            "Bài mở gần nhất sẽ nằm ở đây.", Icons.Rounded.LibraryMusic, m, strong = true, onClick = onBrowse)
    }
    val study = @Composable { m: Modifier ->
        if (next != null) TaskCard("Học tiếp", next.lesson.title, "${next.stage.title} · đã đạt $learnt/$total bài", Icons.Rounded.School, m,
            progress = if (total > 0) learnt.toFloat() / total else null) { onOpenLesson(next.lesson) }
        else TaskCard("Học đàn", if (total > 0) "Đã đạt cả $total bài" else "Đang tải khóa học…", "Mở khóa học để ôn lại.", Icons.Rounded.School, m, onClick = onLearn)
    }
    val beat = @Composable { m: Modifier ->
        TaskCard("Luyện theo nhịp", "${rhythm.bpm} BPM", "${rhythm.beats} phách. Chạm để bắt đầu.", Icons.Rounded.Timer, m, onClick = onRhythm)
    }
    val gap = Arrangement.spacedBy(12.dp)
    when {
        size.twoPane -> Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = gap) {
            play(Modifier.weight(1.3f).fillMaxHeight()); study(Modifier.weight(1f).fillMaxHeight()); beat(Modifier.weight(0.9f).fillMaxHeight())
        }
        size.roomy -> Column(verticalArrangement = gap) {
            play(Modifier.fillMaxWidth())
            Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = gap) { study(Modifier.weight(1f).fillMaxHeight()); beat(Modifier.weight(1f).fillMaxHeight()) }
        }
        else -> Column(verticalArrangement = gap) { play(Modifier.fillMaxWidth()); study(Modifier.fillMaxWidth()); beat(Modifier.fillMaxWidth()) }
    }
}

@Composable
private fun TaskCard(
    label: String,
    title: String,
    detail: String,
    icon: ImageVector,
    modifier: Modifier,
    strong: Boolean = false,
    progress: Float? = null,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val ink = if (strong) colors.onPrimaryContainer else colors.onSurface
    Surface(onClick = onClick, modifier = modifier, shape = MaterialTheme.shapes.large,
        color = if (strong) colors.primaryContainer else colors.surfaceContainerHigh, contentColor = ink) {
        Column(Modifier.padding(20.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(label, Modifier.weight(1f), style = MaterialTheme.typography.labelLarge, color = if (strong) ink else colors.primary)
                Icon(icon, null, Modifier.size(28.dp), tint = if (strong) ink else colors.primary)
            }
            Text(title, Modifier.padding(top = 6.dp), style = MaterialTheme.typography.headlineSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(detail, Modifier.padding(top = 4.dp), style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis,
                color = if (strong) ink.copy(alpha = 0.85f) else colors.onSurfaceVariant)
            if (progress != null) {
                Spacer(Modifier.weight(1f, fill = false).heightIn(min = 12.dp))
                LinearProgressIndicator({ progress }, Modifier.fillMaxWidth().height(5.dp), color = if (strong) ink else colors.primary,
                    trackColor = ink.copy(alpha = 0.18f), gapSize = 0.dp, drawStopIndicator = {})
            }
        }
    }
}
