package com.alittlewin.pianolink.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.items as rowItems
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.SearchOff
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.alittlewin.pianolink.app.PianoViewModel
import com.alittlewin.pianolink.learn.Curriculum
import com.alittlewin.pianolink.learn.LearnFilter
import com.alittlewin.pianolink.learn.LearnProgress
import com.alittlewin.pianolink.learn.Lesson
import com.alittlewin.pianolink.learn.LessonCompletion
import com.alittlewin.pianolink.learn.LessonEntry
import com.alittlewin.pianolink.learn.LessonHandFilter
import com.alittlewin.pianolink.learn.Stage

private const val MAX_REVIEWS_SHOWN = 3

/** "Học đàn": the course from the first keys to full pieces. The next lesson leads, then the reviews, then the stages. */
@Composable
fun LearnScreen(vm: PianoViewModel, onPiano: () -> Unit, onSettings: () -> Unit, onConnect: () -> Unit, onOpen: (Lesson) -> Unit) {
    val stages by vm.stages.collectAsStateWithLifecycle()
    val entries by vm.lessonEntries.collectAsStateWithLifecycle()
    val filter by vm.learnFilter.collectAsStateWithLifecycle()
    val pinnedLessons by vm.pinnedLessons.collectAsStateWithLifecycle()
    val recentLessons by vm.recentLessons.collectAsStateWithLifecycle()
    val stars by vm.stars.collectAsStateWithLifecycle()
    val connection by vm.connection.collectAsStateWithLifecycle()
    val learner by vm.learner.collectAsStateWithLifecycle()
    val learners by vm.learners.collectAsStateWithLifecycle()
    val reviews by vm.reviews.collectAsStateWithLifecycle()
    val player by vm.player.collectAsStateWithLifecycle()
    var showMetronome by rememberSaveable { mutableStateOf(false) }
    var showLearners by rememberSaveable { mutableStateOf(false) }

    val pinned = remember(pinnedLessons) { pinnedLessons.toSet() }
    val entryIds = remember(entries) { entries.mapTo(HashSet()) { it.lesson.id } }
    // Reviews due by the end of today, so a lesson due this evening is offered in the morning.
    val dayEnd = remember(reviews) {
        java.time.LocalDate.now().plusDays(1).atStartOfDay(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
    }
    val due = remember(reviews, stages, dayEnd) {
        reviews.filter { it.dueMillis < dayEnd }.mapNotNull { r -> Curriculum.find(stages, r.lessonId)?.lesson }
    }
    val dueIds = remember(due) { due.mapTo(HashSet()) { it.id } }
    val next = remember(stages, stars) { Curriculum.nextUp(stages, stars) }
    val filtered = remember(filter, entries, stars, pinnedLessons, recentLessons, dueIds) {
        if (filter.isActive) filter.apply(entries, stars, pinnedLessons, recentLessons, dueIds) else emptyList()
    }
    val byStage = remember(entries) { entries.groupBy { it.stage.id } }
    val currentStage = stages.firstOrNull { s -> s.lessons.any { it.id == next?.id } } ?: stages.firstOrNull()
    // Null until the user picks one, so the stage in progress is the one shown.
    var pickedStage by rememberSaveable { mutableStateOf<String?>(null) }
    // Comma-joined ids of the open stages; null until the user folds one.
    var openStages by rememberSaveable { mutableStateOf<String?>(null) }

    val focus = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val size = windowSize()
    val openLesson: (Lesson) -> Unit = { keyboard?.hide(); focus.clearFocus(); onOpen(it) }
    val currentId = player.lesson?.lesson?.id
    val row: @Composable (LessonEntry, Boolean) -> Unit = { e, showStage ->
        LessonRow(e, stars[e.lesson.id] ?: 0, e.lesson.id in pinned, { openLesson(e.lesson) }, { vm.togglePinLesson(e.lesson.id) },
            current = e.lesson.id == currentId, showStage = showStage, note = if (e.lesson.id == next?.id) "Bài kế tiếp" else null)
    }

    Column(Modifier.fillMaxSize()) {
        ScreenHeader("Học đàn") {
            LearnerButton(learner.name, size.roomy) { showLearners = true }
            IconButton(onClick = { showMetronome = true }) { Icon(MetronomeIcon, "Máy đếm nhịp") }
            HeaderActions(connection, onPiano, onSettings)
        }
        if (stages.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            return@Column
        }
        val search = @Composable { m: Modifier ->
            SearchField(filter.query, { q -> vm.updateLearnFilter { it.copy(query = q) } }, m,
                placeholder = "Tìm bài học, giọng, nhịp, chặng…", description = "Tìm kiếm bài học")
        }
        val chips = @Composable { m: Modifier, padding: PaddingValues ->
            LearnFilterRow(filter, stages.map { it.level }.distinct(), pinnedLessons.count { it in entryIds }, recentLessons.count { it in entryIds },
                dueIds.size, vm::updateLearnFilter, m, padding)
        }
        if (size.twoPane) Row(Modifier.padding(horizontal = size.margin), verticalAlignment = Alignment.CenterVertically) {
            search(Modifier.width(340.dp)); chips(Modifier.weight(1f), PaddingValues(start = 16.dp))
        } else {
            search(Modifier.fillMaxWidth().padding(horizontal = size.margin)); chips(Modifier.fillMaxWidth(), PaddingValues(horizontal = size.margin))
        }

        when {
            filter.isActive -> Results(filtered, entries.size, filter, size, vm, openLesson) { row(it, true) }
            size.twoPane -> Row(Modifier.fillMaxSize().padding(top = 8.dp)) {
                val shown = stages.firstOrNull { it.id == pickedStage } ?: currentStage ?: return@Row
                LazyColumn(Modifier.width(364.dp).fillMaxHeight(), contentPadding = PaddingValues(start = size.margin, bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    item(key = "next") { NextCard(stages, stars, next, openLesson) }
                    if (due.isNotEmpty()) item(key = "review") { ReviewCard(due, openLesson) { vm.updateLearnFilter { it.copy(dueOnly = true) } } }
                    item(key = "path") { SectionTitle("Lộ trình", Modifier.padding(top = 4.dp)) }
                    itemsIndexed(stages, key = { _, s -> s.id }) { i, stage ->
                        StageItem(i + 1, stage, stars, selected = stage.id == shown.id) { pickedStage = stage.id }
                    }
                }
                val list = rememberLazyListState()
                LaunchedEffect(shown.id) { list.scrollToItem(0) }
                LazyColumn(Modifier.weight(1f).fillMaxHeight(), list, contentPadding = PaddingValues(start = 16.dp, end = size.margin - 8.dp, bottom = 24.dp)) {
                    item(key = "stage") {
                        Column(Modifier.padding(start = 12.dp, bottom = 8.dp)) {
                            Text("${stages.indexOf(shown) + 1}. ${shown.title}", style = MaterialTheme.typography.titleLarge, modifier = Modifier.semantics { heading() })
                            if (shown.summary.isNotBlank()) Text(shown.summary, style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 2.dp))
                        }
                    }
                    items(byStage[shown.id].orEmpty(), key = { it.lesson.id }) { row(it, false) }
                }
            }
            else -> {
                val open = openStages?.split(',')?.filter { it.isNotEmpty() }?.toSet() ?: setOfNotNull(currentStage?.id)
                LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = size.margin, end = size.margin, top = 8.dp, bottom = 24.dp)) {
                    item(key = "next") { NextCard(stages, stars, next, openLesson) }
                    if (due.isNotEmpty()) item(key = "review") {
                        ReviewCard(due, openLesson, Modifier.padding(top = 12.dp)) { vm.updateLearnFilter { it.copy(dueOnly = true) } }
                    }
                    item(key = "path") {
                        val allOpen = stages.all { it.id in open }
                        SectionTitle("Lộ trình", Modifier.padding(top = 12.dp)) {
                            TextButton(onClick = { openStages = if (allOpen) "" else stages.joinToString(",") { it.id } }) {
                                Text(if (allOpen) "Thu gọn hết" else "Mở hết")
                            }
                        }
                    }
                    stages.forEachIndexed { i, stage ->
                        val expanded = stage.id in open
                        item(key = "stage:${stage.id}") {
                            StageItem(i + 1, stage, stars, expanded = expanded) {
                                openStages = (if (expanded) open - stage.id else open + stage.id).joinToString(",")
                            }
                        }
                        if (expanded) items(byStage[stage.id].orEmpty(), key = { "lesson:${it.lesson.id}" }) { row(it, false) }
                    }
                }
            }
        }
    }
    if (showMetronome) MetronomeSheet(vm, onConnect) { showMetronome = false }
    if (showLearners) LearnersDialog(learners, learner, vm::switchLearner, vm::addLearner, vm::renameLearner, vm::removeLearner) { showLearners = false }
}

@Composable
private fun LearnerButton(name: String, roomy: Boolean, onClick: () -> Unit) {
    if (roomy) TextButton(onClick = onClick, modifier = Modifier.semantics { contentDescription = "Người học: $name. Đổi người học" }) {
        Icon(Icons.Rounded.Person, null, Modifier.size(20.dp))
        Text(name, Modifier.padding(start = 8.dp).widthIn(max = 140.dp), maxLines = 1, overflow = TextOverflow.Ellipsis)
    } else IconButton(onClick = onClick) { Icon(Icons.Rounded.Person, "Người học: $name. Đổi người học") }
}

@Composable
private fun Results(
    filtered: List<LessonEntry>, total: Int, filter: LearnFilter, size: WindowSize, vm: PianoViewModel,
    onOpen: (Lesson) -> Unit, row: @Composable (LessonEntry) -> Unit,
) {
    if (filtered.isEmpty()) {
        EmptyState(Icons.Rounded.SearchOff, "Không có bài học nào khớp",
            if (filter.activeFilterCount > 0) "Bỏ bớt bộ lọc hoặc đổi từ khóa." else "Thử từ khóa khác hoặc xem lại chính tả.", Modifier.padding(top = 24.dp)) {
            FilledTonalButton(onClick = vm::clearLearnFilter) { Text(if (filter.activeFilterCount > 0) "Xóa bộ lọc" else "Xóa tìm kiếm") }
        }
        return
    }
    val grid = rememberLazyGridState()
    LaunchedEffect(filter) { grid.scrollToItem(0) }
    LazyVerticalGrid(GridCells.Fixed(if (size.width >= 720.dp) 2 else 1), state = grid, modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = size.margin, end = size.margin, bottom = 24.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        item(key = "count", span = { GridItemSpan(maxLineSpan) }) {
            SectionTitle("${filtered.size} trên $total bài") {
                TextButton(onClick = vm::clearLearnFilter) { Text("Về lộ trình") }
            }
        }
        gridItems(filtered, key = { it.lesson.id }) { row(it) }
    }
}

/** One-tap filters: favourites and recents first, then progress, level and hands. */
@Composable
private fun LearnFilterRow(
    filter: LearnFilter, levels: List<String>, pinnedCount: Int, recentCount: Int, dueCount: Int,
    onUpdate: ((LearnFilter) -> LearnFilter) -> Unit, modifier: Modifier, padding: PaddingValues,
) {
    LazyRow(modifier.height(56.dp), contentPadding = padding, horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        item(key = "pinned") {
            FilterChip(filter.pinnedOnly, { onUpdate { it.copy(pinnedOnly = !it.pinnedOnly) } }, { Text("Yêu thích · $pinnedCount") },
                leadingIcon = { Icon(Icons.Rounded.Favorite, null, Modifier.size(18.dp)) })
        }
        item(key = "recent") {
            FilterChip(filter.recentOnly, { onUpdate { it.copy(recentOnly = !it.recentOnly) } }, { Text("Gần đây · $recentCount") },
                leadingIcon = { Icon(Icons.Rounded.History, null, Modifier.size(18.dp)) })
        }
        if (dueCount > 0 || filter.dueOnly) item(key = "due") {
            FilterChip(filter.dueOnly, { onUpdate { it.copy(dueOnly = !it.dueOnly) } }, { Text("Cần ôn · $dueCount") })
        }
        rowItems(LessonCompletion.entries, key = { it.name }) { c ->
            val on = filter.completion == c
            FilterChip(on, { onUpdate { it.copy(completion = if (on) null else c) } }, { Text(c.label) })
        }
        rowItems(levels, key = { "level:$it" }) { level ->
            val on = level in filter.levels
            FilterChip(on, { onUpdate { it.copy(levels = if (on) it.levels - level else it.levels + level) } }, { Text(level) })
        }
        rowItems(LessonHandFilter.entries, key = { "hand:${it.name}" }) { hand ->
            val on = hand in filter.hands
            FilterChip(on, { onUpdate { it.copy(hands = if (on) it.hands - hand else it.hands + hand) } }, { Text(hand.label) })
        }
    }
}

/** The one thing to do next in the course, and how far the course has come. */
@Composable
private fun NextCard(stages: List<Stage>, stars: Map<String, Int>, next: Lesson?, onOpen: (Lesson) -> Unit) {
    val lessons = remember(stages) { stages.flatMap { it.lessons } }
    val done = lessons.count { Curriculum.learnt(stars[it.id] ?: 0) }
    val earned = lessons.sumOf { stars[it.id] ?: 0 }
    val colors = MaterialTheme.colorScheme
    Surface(onClick = { next?.let(onOpen) }, modifier = Modifier.fillMaxWidth(), enabled = next != null, shape = MaterialTheme.shapes.large, color = colors.primaryContainer,
        contentColor = colors.onPrimaryContainer) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f).padding(end = 12.dp)) {
                    Text(when { next == null -> "Hoàn thành lộ trình"; done == 0 -> "Bài đầu tiên"; else -> "Bài kế tiếp" }, style = MaterialTheme.typography.bodyMedium)
                    Text(next?.title ?: "Thử lấy đủ 3 sao ở các bài đã học", style = MaterialTheme.typography.titleMedium,
                        maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
                if (next != null) Button(onClick = { onOpen(next) }, modifier = Modifier.heightIn(min = 48.dp)) { Text(if (done == 0) "Bắt đầu" else "Học tiếp", maxLines = 1) }
            }
            LinearProgressIndicator(
                progress = { if (lessons.isEmpty()) 0f else done.toFloat() / lessons.size },
                modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                trackColor = colors.onPrimaryContainer.copy(alpha = 0.18f), drawStopIndicator = {},
            )
            Text("$done/${lessons.size} bài đạt · $earned/${lessons.size * LearnProgress.MAX_STARS} sao", style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(top = 8.dp))
        }
    }
}

/** Learnt lessons due again today: playing them now keeps them in the fingers. */
@Composable
private fun ReviewCard(due: List<Lesson>, onOpen: (Lesson) -> Unit, modifier: Modifier = Modifier, onShowAll: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Surface(modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large, color = colors.surfaceContainerHigh) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
            Text("Cần ôn hôm nay · ${due.size} bài", style = MaterialTheme.typography.titleSmall)
            Text("Đạt 2 sao theo nhịp để giãn lịch ôn.", style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
            due.take(MAX_REVIEWS_SHOWN).forEach { lesson ->
                Row(Modifier.fillMaxWidth().clip(MaterialTheme.shapes.small).clickable { onOpen(lesson) }.heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(lesson.title, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = colors.onSurfaceVariant)
                }
            }
            if (due.size > MAX_REVIEWS_SHOWN) TextButton(onClick = onShowAll, contentPadding = PaddingValues(0.dp)) { Text("Xem cả ${due.size} bài") }
        }
    }
}

/** A stage of the course: a tab of the left pane when [expanded] is null, a foldable heading otherwise. */
@Composable
private fun StageItem(number: Int, stage: Stage, stars: Map<String, Int>, selected: Boolean = false, expanded: Boolean? = null, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val done = stage.lessons.count { Curriculum.learnt(stars[it.id] ?: 0) }
    val complete = done == stage.lessons.size
    Surface(
        onClick = onClick, shape = RoundedCornerShape(14.dp), color = if (selected) colors.secondaryContainer else Color.Transparent,
        contentColor = if (selected) colors.onSecondaryContainer else colors.onSurface,
        modifier = Modifier.fillMaxWidth().semantics {
            if (expanded == null) this.selected = selected else stateDescription = if (expanded) "Đang mở" else "Đang gập"
        },
    ) {
        Row(Modifier.heightIn(min = 60.dp).padding(horizontal = 12.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("$number. ${stage.title}", style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(stage.level, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
            }
            if (complete) Icon(Icons.Rounded.Check, "Đã đạt cả chặng", Modifier.padding(start = 8.dp).size(20.dp), tint = colors.primary)
            Text("$done/${stage.lessons.size}", Modifier.padding(start = 8.dp), style = MaterialTheme.typography.titleSmall,
                color = if (complete) colors.primary else colors.onSurfaceVariant)
            if (expanded != null) Icon(if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, null, Modifier.padding(start = 8.dp), tint = colors.onSurfaceVariant)
        }
    }
}
