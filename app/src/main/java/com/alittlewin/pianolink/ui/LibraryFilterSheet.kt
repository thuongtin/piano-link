package com.alittlewin.pianolink.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.alittlewin.pianolink.app.PianoViewModel
import com.alittlewin.pianolink.library.Density
import com.alittlewin.pianolink.library.DurationBucket
import com.alittlewin.pianolink.library.LibraryCollection
import com.alittlewin.pianolink.library.LibraryFilter
import com.alittlewin.pianolink.library.Mood
import com.alittlewin.pianolink.library.Piece
import kotlinx.coroutines.flow.first

internal fun <T> Set<T>.toggle(value: T, on: Boolean): Set<T> = if (on) this + value else this - value

/** Every filter, common ones first. Composers have their own sheet or pane but stay reachable at the end. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun FilterSheet(
    all: List<Piece>,
    filter: LibraryFilter,
    visibleCount: Int,
    lessonCount: Int,
    vm: PianoViewModel,
    onDismiss: () -> Unit,
) {
    val composers = remember(all) { all.groupingBy { it.composer }.eachCount().entries.sortedByDescending { it.value } }
    val licenses = remember(all) { all.groupingBy { it.license }.eachCount().entries.sortedByDescending { it.value } }
    val modes = remember(all) { all.groupingBy { it.mode ?: "unknown" }.eachCount() }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Text("Bộ lọc", style = MaterialTheme.typography.headlineSmall, modifier = Modifier.padding(horizontal = 24.dp).semantics { heading() })
        // The sections scroll; the actions below stay on screen.
        Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(horizontal = 24.dp).padding(bottom = 8.dp)) {
            Section("Trạng thái") {
                Toggle("Yêu thích", filter.favoritesOnly) { on -> vm.updateFilter { it.copy(favoritesOnly = on) } }
                Toggle("Mở gần đây", filter.recentOnly) { on -> vm.updateFilter { it.copy(recentOnly = on) } }
                Toggle("Có bản nhạc", filter.sheetOnly) { on -> vm.updateFilter { it.copy(sheetOnly = on) } }
            }
            Section("Tâm trạng") {
                Mood.entries.forEach { m ->
                    val n = all.count { m in it.moods }
                    if (n > 0) Toggle("${m.label} · $n", m in filter.moods) { on -> vm.updateFilter { it.copy(moods = it.moods.toggle(m, on)) } }
                }
            }
            Section("Bộ sưu tập") {
                LibraryCollection.entries.forEach { c ->
                    val n = all.count { it.collection == c }
                    if (n > 0) Toggle("${c.label} · $n", c in filter.collections) { on -> vm.updateFilter { it.copy(collections = it.collections.toggle(c, on)) } }
                }
            }
            Section("Độ dài") {
                DurationBucket.entries.forEach { b ->
                    val n = all.count { it.durationMs in b.range }
                    Toggle("${b.label} · $n", b in filter.durations) { on -> vm.updateFilter { it.copy(durations = it.durations.toggle(b, on)) } }
                }
            }
            Section("Mật độ nốt (đỉnh nốt mỗi giây)") {
                Density.entries.forEach { d ->
                    val n = all.count { it.density == d }
                    if (n > 0) Toggle("${d.label} · $n", d in filter.densities) { on -> vm.updateFilter { it.copy(densities = it.densities.toggle(d, on)) } }
                }
            }
            Section("Giọng") {
                listOf("major" to "Trưởng", "minor" to "Thứ", "unknown" to "Chưa rõ").forEach { (m, label) ->
                    val n = modes[m] ?: 0
                    if (n > 0) Toggle("$label · $n", m in filter.modes) { on -> vm.updateFilter { it.copy(modes = it.modes.toggle(m, on)) } }
                }
            }
            Section("Giấy phép") {
                licenses.forEach { (l, n) ->
                    Toggle("$l · $n", l in filter.licenses) { on -> vm.updateFilter { it.copy(licenses = it.licenses.toggle(l, on)) } }
                }
            }
            Section("Tác giả") {
                composers.forEach { (c, n) ->
                    Toggle("$c · $n", c in filter.composers) { on -> vm.updateFilter { it.copy(composers = it.composers.toggle(c, on)) } }
                }
            }
        }
        SheetActions(
            clearLabel = "Xóa bộ lọc",
            onClear = { vm.updateFilter { LibraryFilter(query = it.query, sort = it.sort) } }.takeIf { filter.activeCount > 0 },
            doneLabel = when {
                visibleCount == 0 && lessonCount > 0 -> "Xem $lessonCount bài học"
                lessonCount > 0 -> "Xem $visibleCount bản · $lessonCount bài học"
                else -> "Xem $visibleCount bản"
            },
            onDone = onDismiss,
        )
    }
}

/** Composers as a plain list, so a long name never competes with thirty chips. Several can be chosen. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ComposerSheet(all: List<Piece>, filter: LibraryFilter, visibleCount: Int, vm: PianoViewModel, onDismiss: () -> Unit) {
    val composers = remember(all) { composerCounts(all) }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Text("Tác giả", style = MaterialTheme.typography.headlineSmall, modifier = Modifier.padding(horizontal = 24.dp).semantics { heading() })
        LazyColumn(Modifier.weight(1f, fill = false), contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)) {
            items(composers, key = { it.first }) { (name, count) ->
                val on = name in filter.composers
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))
                        .toggleable(on, role = Role.Checkbox) { now -> vm.updateFilter { it.copy(composers = it.composers.toggle(name, now)) } }
                        .heightIn(min = 52.dp).padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Checkbox(on, null)
                    Text(name, Modifier.weight(1f).padding(horizontal = 14.dp), style = MaterialTheme.typography.bodyLarge)
                    Text("$count", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        SheetActions(
            clearLabel = "Bỏ chọn",
            onClear = { vm.updateFilter { it.copy(composers = emptySet()) } }.takeIf { filter.composers.isNotEmpty() },
            doneLabel = "Xem $visibleCount bản",
            onDone = onDismiss,
        )
    }
}

internal fun composerCounts(all: List<Piece>): List<Pair<String, Int>> =
    all.groupingBy { it.composer }.eachCount().entries.sortedByDescending { it.value }.map { it.key to it.value }

@Composable
private fun SheetActions(clearLabel: String, onClear: (() -> Unit)?, doneLabel: String, onDone: () -> Unit) {
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
    Row(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
        verticalAlignment = Alignment.CenterVertically) {
        if (onClear != null) TextButton(onClick = onClear, modifier = Modifier.heightIn(min = 48.dp)) { Text(clearLabel) }
        Button(onClick = onDone, modifier = Modifier.heightIn(min = 48.dp)) { Text(doneLabel, maxLines = 1) }
    }
}

@Composable
private fun Section(title: String, content: @Composable () -> Unit) {
    SettingLabel(title)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { content() }
}

@Composable
private fun Toggle(label: String, selected: Boolean, onChange: (Boolean) -> Unit) {
    FilterChip(
        selected = selected,
        onClick = { onChange(!selected) },
        label = { Text(label) },
        leadingIcon = if (selected) ({ Icon(Icons.Rounded.Check, null, Modifier.size(18.dp)) }) else null,
    )
}
