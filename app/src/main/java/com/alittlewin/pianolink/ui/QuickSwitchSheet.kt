package com.alittlewin.pianolink.ui

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.School
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.alittlewin.pianolink.app.PianoViewModel
import com.alittlewin.pianolink.library.LibraryFilter
import com.alittlewin.pianolink.library.SortOrder

private enum class SwitchTab(val label: String) { FAVORITES("Yêu thích"), RECENT("Gần đây"), LESSONS("Bài học") }

/** Another piece without leaving the player: favourites, recents and favourite lessons. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun QuickSwitchSheet(vm: PianoViewModel, onDismiss: () -> Unit) {
    val pieces by vm.pieces.collectAsStateWithLifecycle()
    val favorites by vm.favorites.collectAsStateWithLifecycle()
    val recent by vm.recent.collectAsStateWithLifecycle()
    val entries by vm.lessonEntries.collectAsStateWithLifecycle()
    val pinned by vm.pinnedLessons.collectAsStateWithLifecycle()
    val recentLessons by vm.recentLessons.collectAsStateWithLifecycle()
    val stars by vm.stars.collectAsStateWithLifecycle()
    val player by vm.player.collectAsStateWithLifecycle()
    var tab by rememberSaveable { mutableStateOf(when {
        player.lesson != null -> SwitchTab.LESSONS
        favorites.isEmpty() && recent.isNotEmpty() -> SwitchTab.RECENT
        else -> SwitchTab.FAVORITES
    }) }
    val favoritePieces = remember(pieces, favorites, recent) {
        LibraryFilter(favoritesOnly = true, sort = SortOrder.RECENT).apply(pieces, favorites, recent)
    }
    val recentPieces = remember(pieces, recent) { pieces.associateBy { it.id }.let { byId -> recent.mapNotNull(byId::get) } }
    // Pinned lessons first, then the ones opened lately.
    val lessons = remember(entries, pinned, recentLessons) {
        val byId = entries.associateBy { it.lesson.id }
        (pinned + recentLessons).distinct().mapNotNull(byId::get)
    }
    val currentPiece = player.loaded?.piece?.id.takeIf { player.lesson == null }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Text("Đổi bài nhanh", Modifier.padding(horizontal = 24.dp), style = MaterialTheme.typography.titleLarge)
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 12.dp)) {
            SwitchTab.entries.forEachIndexed { i, t ->
                SegmentedButton(selected = tab == t, onClick = { tab = t }, shape = SegmentedButtonDefaults.itemShape(i, SwitchTab.entries.size),
                    icon = {}, label = { Text(t.label, maxLines = 1) })
            }
        }
        LazyColumn(Modifier.fillMaxWidth(), contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = 24.dp)) {
            when (tab) {
                SwitchTab.LESSONS -> {
                    if (lessons.isEmpty()) item { EmptyState(Icons.Rounded.School, "Chưa có bài học nào", "Bài học đã ghim hoặc mở gần đây sẽ nằm ở đây.") }
                    items(lessons, key = { it.lesson.id }) { e ->
                        LessonRow(e, stars[e.lesson.id] ?: 0, e.lesson.id in pinned, { vm.openLesson(e.lesson); onDismiss() },
                            { vm.togglePinLesson(e.lesson.id) }, current = player.lesson?.lesson?.id == e.lesson.id)
                    }
                }
                else -> {
                    val list = if (tab == SwitchTab.FAVORITES) favoritePieces else recentPieces
                    if (list.isEmpty()) item {
                        if (tab == SwitchTab.FAVORITES) EmptyState(Icons.Rounded.FavoriteBorder, "Chưa có bản nhạc yêu thích", "Bấm hình trái tim cạnh tên bài để thêm vào đây.")
                        else EmptyState(Icons.Rounded.History, "Chưa mở bản nhạc nào")
                    }
                    items(list, key = { it.id }) { p ->
                        PieceRow(p, p.id in favorites, p.id == currentPiece, { vm.open(p); onDismiss() }, { vm.toggleFavorite(p.id) })
                    }
                }
            }
        }
    }
}
