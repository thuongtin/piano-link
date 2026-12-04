package com.alittlewin.pianolink.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items as rowItems
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.SearchOff
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.alittlewin.pianolink.app.LatencyTest
import com.alittlewin.pianolink.app.PianoViewModel
import com.alittlewin.pianolink.learn.Curriculum
import com.alittlewin.pianolink.learn.LearnFilter
import com.alittlewin.pianolink.learn.LearnProgress
import com.alittlewin.pianolink.learn.Learner
import com.alittlewin.pianolink.learn.LearnerProfiles
import com.alittlewin.pianolink.learn.Lesson
import com.alittlewin.pianolink.learn.LessonCompletion
import com.alittlewin.pianolink.learn.LessonEntry
import com.alittlewin.pianolink.learn.LessonHandFilter
import com.alittlewin.pianolink.learn.Stage
import com.alittlewin.pianolink.practice.LatencyEstimate

private const val MAX_QUICK_ACCESS = 5
private const val MAX_REVIEWS_SHOWN = 4

/** "Học đàn": the course from the first keys to full pieces, with search, quick filters, pins and stars. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun LearnScreen(vm: PianoViewModel, onConnect: () -> Unit, onOpen: (Lesson) -> Unit, onBack: () -> Unit) {
    val stages by vm.stages.collectAsStateWithLifecycle()
    val entries by vm.lessonEntries.collectAsStateWithLifecycle()
    val learnFilter by vm.learnFilter.collectAsStateWithLifecycle()
    val pinnedLessons by vm.pinnedLessons.collectAsStateWithLifecycle()
    val recentLessons by vm.recentLessons.collectAsStateWithLifecycle()
    val stars by vm.stars.collectAsStateWithLifecycle()
    val connection by vm.connection.collectAsStateWithLifecycle()
    val learner by vm.learner.collectAsStateWithLifecycle()
    val learners by vm.learners.collectAsStateWithLifecycle()
    val reviews by vm.reviews.collectAsStateWithLifecycle()
    val latencyMs by vm.latencyMs.collectAsStateWithLifecycle()

    var showMetronome by rememberSaveable { mutableStateOf(false) }
    var showLearners by rememberSaveable { mutableStateOf(false) }
    var showLatency by rememberSaveable { mutableStateOf(false) }

    val entryIds = remember(entries) { entries.mapTo(HashSet()) { it.lesson.id } }
    val pinnedSet = remember(pinnedLessons) { pinnedLessons.toSet() }
    val availablePinnedCount = remember(pinnedLessons, entryIds) { pinnedLessons.count { it in entryIds } }
    val availableRecentCount = remember(recentLessons, entryIds) { recentLessons.count { it in entryIds } }
    val levels = remember(stages) { stages.map { it.level }.distinct() }

    // Reviews due by the end of today, so a lesson due this evening is offered in the morning.
    val dayEnd = remember(reviews) {
        java.time.LocalDate.now().plusDays(1).atStartOfDay(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
    }
    val due = remember(reviews, stages, dayEnd) {
        reviews.filter { it.dueMillis < dayEnd }.mapNotNull { r -> Curriculum.find(stages, r.lessonId)?.lesson }
    }
    val dueIds = remember(due) { due.mapTo(HashSet()) { it.id } }
    val next = remember(stages, stars) { Curriculum.nextUp(stages, stars) }

    val quickAccess = remember(entries, pinnedLessons, recentLessons) {
        LearnFilter.quickAccess(entries, pinnedLessons, recentLessons, maxItems = MAX_QUICK_ACCESS)
    }
    val filtered = remember(learnFilter, entries, stars, pinnedLessons, recentLessons, dueIds) {
        if (learnFilter.isActive) learnFilter.apply(entries, stars, pinnedLessons, recentLessons, dueIds) else entries
    }

    // Comma-joined ids of the open stages; null until the user folds one, so the stage in progress starts open.
    var openStages by rememberSaveable { mutableStateOf<String?>(null) }
    val current = stages.firstOrNull { s -> s.lessons.any { it.id == next?.id } } ?: stages.firstOrNull()
    val open = openStages?.split(',')?.filter { it.isNotEmpty() }?.toSet() ?: setOfNotNull(current?.id)

    val gridState = rememberLazyGridState()
    val focus = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    LaunchedEffect(learnFilter) { gridState.scrollToItem(0) }
    LaunchedEffect(gridState.isScrollInProgress) {
        if (gridState.isScrollInProgress) { keyboard?.hide(); focus.clearFocus() }
    }
    val openLesson: (Lesson) -> Unit = { lesson ->
        keyboard?.hide(); focus.clearFocus()
        onOpen(lesson)
    }

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Về thư viện") } },
                title = {
                    Column {
                        Text("Học đàn", fontWeight = FontWeight.SemiBold)
                        Text(
                            if (entries.isEmpty()) "Đang tải khóa học…" else "${entries.size} bài · ${stages.size} chặng",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                },
                actions = {
                    ConnectionChip(connection, onConnect)
                    IconButton(onClick = { showMetronome = true }) { Icon(MetronomeIcon, "Máy đếm nhịp") }
                },
            )
        },
    ) { padding ->
        if (stages.isEmpty()) {
            Box(Modifier.padding(padding).fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            return@Scaffold
        }
        BoxWithConstraints(Modifier.padding(padding).fillMaxSize()) {
            val wide = maxWidth >= 600.dp
            val columns = if (wide) 2 else 1
            Column(Modifier.fillMaxSize()) {
                SearchField(
                    query = learnFilter.query,
                    onChange = { q -> vm.updateLearnFilter { it.copy(query = q) } },
                    placeholder = "Tìm bài tập, giọng, nhịp, chặng…",
                    description = "Tìm kiếm bài tập",
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                )
                LearnFilterRow(
                    filter = learnFilter,
                    levels = levels,
                    pinnedCount = availablePinnedCount,
                    recentCount = availableRecentCount,
                    dueCount = dueIds.size,
                    onUpdate = vm::updateLearnFilter,
                )
                if (learnFilter.isActive) {
                    FilterResultBar(
                        shown = filtered.size,
                        total = entries.size,
                        hasFilters = learnFilter.activeFilterCount > 0,
                        onClearFilters = { vm.updateLearnFilter { it.clearFilters() } },
                    )
                }
                LazyVerticalGrid(
                    columns = GridCells.Fixed(columns),
                    state = gridState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 24.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    if (learnFilter.isActive) {
                        if (filtered.isEmpty()) {
                            item(key = "empty_results", span = { GridItemSpan(maxLineSpan) }) {
                                LearnEmptyResult(
                                    hasQuery = learnFilter.query.isNotBlank(),
                                    hasFilters = learnFilter.activeFilterCount > 0,
                                    onClearFilters = { vm.updateLearnFilter { it.clearFilters() } },
                                    onClearQuery = { vm.updateLearnFilter { it.copy(query = "") } },
                                    onClearAll = vm::clearLearnFilter,
                                )
                            }
                        } else {
                            items(filtered, key = { "result:${it.lesson.id}" }) { entry ->
                                LessonCard(
                                    number = entry.number,
                                    lesson = entry.lesson,
                                    stars = stars[entry.lesson.id] ?: 0,
                                    isNext = entry.lesson.id == next?.id,
                                    pinned = entry.lesson.id in pinnedSet,
                                    stageLabel = entry.stageLabel,
                                    onTogglePin = { vm.togglePinLesson(entry.lesson.id) },
                                    onClick = { openLesson(entry.lesson) },
                                )
                            }
                        }
                    } else {
                        if (quickAccess.isNotEmpty()) {
                            item(key = "quick_access", span = { GridItemSpan(maxLineSpan) }) {
                                QuickAccessSection(
                                    entries = quickAccess,
                                    pinnedSet = pinnedSet,
                                    stars = stars,
                                    wide = wide,
                                    onOpen = openLesson,
                                    onTogglePin = vm::togglePinLesson,
                                )
                            }
                        }
                        item(key = "progress", span = { GridItemSpan(maxLineSpan) }) {
                            ProgressCard(stages, stars, next, openLesson)
                        }
                        item(key = "tools", span = { GridItemSpan(maxLineSpan) }) {
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                AssistChip(
                                    onClick = { showLearners = true },
                                    label = { Text("Người học: ${learner.name}", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                    leadingIcon = { Icon(Icons.Rounded.Person, null, Modifier.size(18.dp)) },
                                )
                                AssistChip(
                                    onClick = { showLatency = true },
                                    label = { Text(if (latencyMs > 0) "Độ trễ Bluetooth: $latencyMs ms" else "Đo độ trễ Bluetooth", maxLines = 1) },
                                    leadingIcon = { Icon(Icons.Rounded.Timer, null, Modifier.size(18.dp)) },
                                )
                            }
                        }
                        if (due.isNotEmpty()) {
                            item(key = "review", span = { GridItemSpan(maxLineSpan) }) {
                                ReviewCard(
                                    due = due,
                                    planned = reviews.size,
                                    onOpen = openLesson,
                                    onShowAll = { vm.updateLearnFilter { it.copy(dueOnly = true) } },
                                )
                            }
                        }
                        item(key = "stages_bar", span = { GridItemSpan(maxLineSpan) }) {
                            val allExpanded = stages.all { it.id in open }
                            StagesControlBar(
                                stageCount = stages.size,
                                anyExpanded = open.isNotEmpty(),
                                allExpanded = allExpanded,
                                onExpandAll = { openStages = stages.joinToString(",") { it.id } },
                                onCollapseAll = { openStages = "" },
                            )
                        }
                        stages.forEachIndexed { sIdx, stage ->
                            val expanded = stage.id in open
                            item(key = "stage:${stage.id}", span = { GridItemSpan(maxLineSpan) }) {
                                StageHeader(sIdx + 1, stage, stars, expanded) {
                                    openStages = (if (expanded) open - stage.id else open + stage.id).joinToString(",")
                                }
                            }
                            if (expanded) {
                                itemsIndexed(stage.lessons, key = { _, lesson -> "lesson:${lesson.id}" }) { idx, lesson ->
                                    LessonCard(
                                        number = idx + 1,
                                        lesson = lesson,
                                        stars = stars[lesson.id] ?: 0,
                                        isNext = lesson.id == next?.id,
                                        pinned = lesson.id in pinnedSet,
                                        onTogglePin = { vm.togglePinLesson(lesson.id) },
                                        onClick = { openLesson(lesson) },
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
    if (showMetronome) MetronomeSheet(vm, onConnect) { showMetronome = false }
    if (showLearners) LearnersDialog(learners, learner, vm::switchLearner, vm::addLearner, vm::renameLearner, vm::removeLearner) { showLearners = false }
    if (showLatency) {
        val test by vm.latencyTest.collectAsStateWithLifecycle()
        LatencyDialog(test, latencyMs, onStart = vm::startLatencyTest, onSave = { vm.saveLatency(it); showLatency = false },
            onDismiss = { vm.closeLatencyTest(); showLatency = false })
    }
}

/** One-tap horizontal filter chips: status/quick filters, course levels and hands. */
@Composable
private fun LearnFilterRow(
    filter: LearnFilter,
    levels: List<String>,
    pinnedCount: Int,
    recentCount: Int,
    dueCount: Int,
    onUpdate: ((LearnFilter) -> LearnFilter) -> Unit,
) {
    LazyRow(
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        item(key = "f:pinned") {
            FilterChip(
                selected = filter.pinnedOnly,
                onClick = { onUpdate { it.copy(pinnedOnly = !it.pinnedOnly) } },
                label = { Text(if (pinnedCount > 0) "Đã ghim · $pinnedCount" else "Đã ghim") },
                leadingIcon = { Icon(Icons.Rounded.PushPin, null, Modifier.size(16.dp)) },
            )
        }
        item(key = "f:recent") {
            FilterChip(
                selected = filter.recentOnly,
                onClick = { onUpdate { it.copy(recentOnly = !it.recentOnly) } },
                label = { Text(if (recentCount > 0) "Gần đây · $recentCount" else "Gần đây") },
                leadingIcon = { Icon(Icons.Rounded.History, null, Modifier.size(16.dp)) },
            )
        }
        if (dueCount > 0 || filter.dueOnly) {
            item(key = "f:due") {
                FilterChip(
                    selected = filter.dueOnly,
                    onClick = { onUpdate { it.copy(dueOnly = !it.dueOnly) } },
                    label = { Text(if (dueCount > 0) "Cần ôn · $dueCount" else "Cần ôn") },
                    leadingIcon = { Icon(Icons.Rounded.Schedule, null, Modifier.size(16.dp)) },
                )
            }
        }
        item(key = "f:unlearnt") {
            val selected = filter.completion == LessonCompletion.UNLEARNT
            FilterChip(
                selected = selected,
                onClick = { onUpdate { it.copy(completion = if (selected) null else LessonCompletion.UNLEARNT) } },
                label = { Text(LessonCompletion.UNLEARNT.label) },
            )
        }
        item(key = "f:learnt") {
            val selected = filter.completion == LessonCompletion.LEARNT
            FilterChip(
                selected = selected,
                onClick = { onUpdate { it.copy(completion = if (selected) null else LessonCompletion.LEARNT) } },
                label = { Text(LessonCompletion.LEARNT.label) },
                leadingIcon = if (selected) ({ Icon(Icons.Rounded.Check, null, Modifier.size(16.dp)) }) else null,
            )
        }
        if (levels.isNotEmpty()) {
            item(key = "sep:levels") { FilterChipSeparator() }
            rowItems(levels, key = { "lvl:$it" }) { level ->
                val selected = level in filter.levels
                FilterChip(
                    selected = selected,
                    onClick = { onUpdate { it.copy(levels = if (selected) it.levels - level else it.levels + level) } },
                    label = { Text(level) },
                )
            }
        }
        item(key = "sep:hands") { FilterChipSeparator() }
        rowItems(LessonHandFilter.entries, key = { "hand:${it.name}" }) { hand ->
            val selected = hand in filter.hands
            FilterChip(
                selected = selected,
                onClick = { onUpdate { it.copy(hands = if (selected) it.hands - hand else it.hands + hand) } },
                label = { Text(hand.label) },
            )
        }
    }
}

@Composable
private fun FilterChipSeparator() {
    Box(
        Modifier
            .padding(horizontal = 2.dp)
            .width(1.dp)
            .height(20.dp)
            .background(MaterialTheme.colorScheme.outlineVariant),
    )
}

@Composable
private fun FilterResultBar(shown: Int, total: Int, hasFilters: Boolean, onClearFilters: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            "Hiển thị $shown / $total bài",
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
        if (hasFilters) {
            TextButton(
                onClick = onClearFilters,
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
            ) {
                Icon(Icons.Rounded.Close, null, Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("Xóa bộ lọc")
            }
        }
    }
}

@Composable
private fun LearnEmptyResult(
    hasQuery: Boolean,
    hasFilters: Boolean,
    onClearFilters: () -> Unit,
    onClearQuery: () -> Unit,
    onClearAll: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 40.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(Icons.Rounded.SearchOff, null, Modifier.size(40.dp), tint = colors.onSurfaceVariant)
        Spacer(Modifier.height(10.dp))
        Text("Không tìm thấy bài tập phù hợp", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(4.dp))
        Text(
            when {
                hasFilters && hasQuery -> "Thử bỏ bớt bộ lọc đang chọn hoặc đổi từ khóa."
                hasFilters -> "Chưa có bài nào khớp với bộ lọc đang chọn."
                else -> "Thử từ khóa khác hoặc kiểm tra lại chính tả."
            },
            style = MaterialTheme.typography.bodyMedium,
            color = colors.onSurfaceVariant,
        )
        Spacer(Modifier.height(14.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            if (hasFilters) {
                FilledTonalButton(onClick = onClearFilters) { Text("Xóa bộ lọc") }
                if (hasQuery) {
                    TextButton(onClick = onClearAll) { Text("Xóa tất cả") }
                }
            } else if (hasQuery) {
                FilledTonalButton(onClick = onClearQuery) { Text("Xóa tìm kiếm") }
            }
        }
    }
}

/** Compact horizontal strip for pinned and recently opened lessons, one tap to jump straight in. */
@Composable
private fun QuickAccessSection(
    entries: List<LessonEntry>,
    pinnedSet: Set<String>,
    stars: Map<String, Int>,
    wide: Boolean,
    onOpen: (Lesson) -> Unit,
    onTogglePin: (String) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val cardWidth = if (wide) 256.dp else 232.dp
    Column {
        Text(
            "Bài đang tập",
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            color = colors.onSurfaceVariant,
            modifier = Modifier.padding(start = 2.dp, bottom = 8.dp),
        )
        LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            rowItems(entries, key = { "quick:${it.lesson.id}" }) { entry ->
                val pinned = entry.lesson.id in pinnedSet
                val earned = stars[entry.lesson.id] ?: 0
                val shape = RoundedCornerShape(16.dp)
                Surface(
                    modifier = Modifier
                        .width(cardWidth)
                        .clip(shape)
                        .then(if (pinned) Modifier.border(1.dp, colors.primary.copy(alpha = 0.35f), shape) else Modifier)
                        .clickable { onOpen(entry.lesson) },
                    shape = shape,
                    color = colors.surfaceContainerHigh,
                ) {
                    Column(Modifier.padding(start = 12.dp, top = 4.dp, end = 2.dp, bottom = 10.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Tag(if (pinned) "Đã ghim" else "Gần đây", strong = pinned)
                            Spacer(Modifier.weight(1f))
                            if (earned > 0) Stars(earned, Modifier.padding(end = 2.dp), size = 13.dp)
                            IconButton(
                                onClick = { onTogglePin(entry.lesson.id) },
                                modifier = Modifier.size(48.dp),
                            ) {
                                Icon(
                                    imageVector = if (pinned) Icons.Rounded.PushPin else Icons.Outlined.PushPin,
                                    contentDescription = if (pinned) "Bỏ ghim ${entry.lesson.title}" else "Ghim ${entry.lesson.title}",
                                    modifier = Modifier.size(18.dp),
                                    tint = if (pinned) colors.primary else colors.onSurfaceVariant,
                                )
                            }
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
                            "Chặng ${entry.stageIndex} · Bài ${entry.number} · ${entry.stage.title}",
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

@Composable
private fun StagesControlBar(
    stageCount: Int,
    anyExpanded: Boolean,
    allExpanded: Boolean,
    onExpandAll: () -> Unit,
    onCollapseAll: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().padding(top = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            "Lộ trình · $stageCount chặng",
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f).padding(start = 2.dp),
        )
        if (anyExpanded) {
            TextButton(onClick = onCollapseAll, contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)) {
                Text("Thu gọn")
            }
        }
        if (!allExpanded) {
            TextButton(onClick = onExpandAll, contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)) {
                Text("Mở tất cả")
            }
        }
    }
}

/** Learnt lessons due again today: playing them now keeps them in the fingers. */
@Composable
private fun ReviewCard(due: List<Lesson>, planned: Int, onOpen: (Lesson) -> Unit, onShowAll: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Surface(shape = RoundedCornerShape(18.dp), color = colors.secondaryContainer) {
        Column(Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.History, null, Modifier.size(20.dp), tint = colors.onSecondaryContainer)
                Text("Ôn tập hôm nay", Modifier.padding(start = 8.dp).weight(1f), style = MaterialTheme.typography.titleSmall,
                    color = colors.onSecondaryContainer, fontWeight = FontWeight.SemiBold)
                Text("${due.size}/$planned bài", style = MaterialTheme.typography.labelMedium, color = colors.onSecondaryContainer)
            }
            Text("Đạt 2 sao theo nhịp để giãn lịch ôn; chưa đạt sẽ ôn lại ngày mai.",
                style = MaterialTheme.typography.bodySmall, color = colors.onSecondaryContainer,
                modifier = Modifier.padding(top = 4.dp, bottom = 4.dp))
            due.take(MAX_REVIEWS_SHOWN).forEach { lesson ->
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable { onOpen(lesson) }.padding(vertical = 8.dp, horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Text(lesson.title, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = colors.onSecondaryContainer,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("Ôn", style = MaterialTheme.typography.labelLarge, color = colors.primary)
                }
            }
            if (due.size > MAX_REVIEWS_SHOWN) {
                TextButton(onClick = onShowAll, contentPadding = PaddingValues(horizontal = 4.dp, vertical = 0.dp)) {
                    Text("Xem tất cả ${due.size} bài cần ôn")
                }
            }
        }
    }
}

/** Who is learning: switch, add, rename, or delete a learner together with their progress. */
@Composable
private fun LearnersDialog(
    learners: List<Learner>, current: Learner,
    onSwitch: (String) -> Unit, onAdd: (String) -> Unit, onRename: (String, String) -> Unit, onRemove: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var newName by rememberSaveable { mutableStateOf("") }
    var editing by rememberSaveable { mutableStateOf<String?>(null) }
    var editName by rememberSaveable { mutableStateOf("") }
    var deleting by rememberSaveable { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Người học") },
        text = {
            Column {
                Text("Mỗi người có sao, bài đã ghim, bước đã qua, lịch ôn tập và kết quả luyện tập riêng.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(8.dp))
                learners.forEach { l ->
                    if (editing == l.id) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            OutlinedTextField(editName, { editName = it }, Modifier.weight(1f), singleLine = true, label = { Text("Tên") },
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                                keyboardActions = KeyboardActions(onDone = { onRename(l.id, editName); editing = null }))
                            IconButton(onClick = { onRename(l.id, editName); editing = null }) { Icon(Icons.Rounded.Check, "Lưu tên") }
                        }
                    } else {
                        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable { onSwitch(l.id) },
                            verticalAlignment = Alignment.CenterVertically) {
                            RadioButton(selected = l.id == current.id, onClick = { onSwitch(l.id) })
                            Text(l.name, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            IconButton(onClick = { editing = l.id; editName = l.name }) { Icon(Icons.Rounded.Edit, "Đổi tên ${l.name}") }
                            if (l.id != LearnerProfiles.MAIN) {
                                IconButton(onClick = { deleting = l.id }) { Icon(Icons.Rounded.Delete, "Xóa ${l.name}") }
                            }
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(newName, { newName = it }, Modifier.weight(1f), singleLine = true, label = { Text("Thêm người học") },
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(onDone = { if (newName.isNotBlank()) { onAdd(newName); newName = "" } }))
                    TextButton(onClick = { onAdd(newName); newName = "" }, enabled = newName.isNotBlank()) { Text("Thêm") }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Xong") } },
    )
    deleting?.let { id ->
        val name = learners.firstOrNull { it.id == id }?.name ?: return@let
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text("Xóa $name?") },
            text = { Text("Sao, bài đã ghim, các bước đã qua, lịch ôn tập và kết quả luyện tập của $name sẽ bị xóa khỏi máy này.") },
            confirmButton = { TextButton(onClick = { onRemove(id); deleting = null }) { Text("Xóa") } },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text("Giữ lại") } },
        )
    }
}

/**
 * Measures the Bluetooth delay: the piano plays 12 high notes, the user strikes any key with each,
 * and the median gap is how much later keys reach the app than they are played.
 */
@Composable
private fun LatencyDialog(test: LatencyTest?, savedMs: Int, onStart: () -> Unit, onSave: (Int) -> Unit, onDismiss: () -> Unit) {
    val result = test?.result
    AlertDialog(
        onDismissRequest = { if (test?.running != true) onDismiss() },
        title = { Text("Độ trễ Bluetooth") },
        text = {
            Column {
                when {
                    test == null -> {
                        Text("Phím bạn bấm cần một khoảng ngắn để qua Bluetooth tới máy. Đo khoảng này một lần để app chấm nhịp công bằng hơn.")
                        Spacer(Modifier.height(8.dp))
                        Text("Bấm Bắt đầu: đàn sẽ gõ ${PianoViewModel.PROBE_BEATS} tiếng nốt Đô cao, đều nhau. Bỏ qua ${PianoViewModel.PROBE_WARMUP} " +
                            "tiếng đầu để bắt nhịp, sau đó bấm một phím bất kỳ đúng lúc nghe mỗi tiếng.",
                            style = MaterialTheme.typography.bodySmall)
                        Spacer(Modifier.height(8.dp))
                        Text(if (savedMs > 0) "Đang dùng: $savedMs ms" else "Chưa đo: app đang chấm như không có độ trễ.",
                            style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                    }
                    test.running -> {
                        val warm = test.beat <= PianoViewModel.PROBE_WARMUP
                        Text(if (warm) "Nghe nhịp, chưa cần bấm" else "Bấm phím đúng lúc nghe tiếng",
                            style = MaterialTheme.typography.titleMedium)
                        LinearProgressIndicator(progress = { if (test.beats == 0) 0f else test.beat.toFloat() / test.beats },
                            modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp))
                        Text("Tiếng ${test.beat}/${test.beats} · đã nghe ${test.keys} lần bấm", style = MaterialTheme.typography.bodySmall)
                    }
                    test.failed != null -> Text(test.failed)
                    result != null && result.usable() -> {
                        Text("Độ trễ đo được: ${result.ms} ms", style = MaterialTheme.typography.titleMedium)
                        Text("${result.samples} lần bấm được tính, lệch nhau khoảng ${result.spreadMs} ms.",
                            style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 4.dp))
                        Text("Lưu để app trừ khoảng này khi chấm nhịp. Đang dùng: $savedMs ms.",
                            style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 4.dp))
                    }
                    result != null && result.ms < 0 -> Text("Chưa nghe đủ lần bấm đúng lúc (${result.samples}/${LatencyEstimate.MIN_SAMPLES} cần có). " +
                        "Đo lại và bấm một phím cùng lúc với mỗi tiếng.")
                    result != null -> Text("Các lần bấm lệch nhau nhiều (khoảng ${result.spreadMs} ms) nên kết quả chưa tin được. " +
                        "Đo lại, bấm đều theo từng tiếng.")
                    else -> Text("Chưa đo được. Thử lại.")
                }
            }
        },
        confirmButton = {
            when {
                test?.running == true -> TextButton(onClick = onDismiss) { Text("Dừng") }
                result != null && result.usable() -> TextButton(onClick = { onSave(result.ms) }) { Text("Lưu") }
                test == null -> TextButton(onClick = onStart) { Text("Bắt đầu") }
                else -> TextButton(onClick = onStart) { Text("Đo lại") }
            }
        },
        dismissButton = {
            if (test?.running != true) Row {
                if (result != null && result.usable()) TextButton(onClick = onStart) { Text("Đo lại") }
                if (test == null && savedMs > 0) TextButton(onClick = { onSave(0) }) { Text("Về 0") }
                TextButton(onClick = onDismiss) { Text(if (test == null) "Đóng" else "Hủy") }
            }
        },
    )
}

@Composable
private fun ProgressCard(stages: List<Stage>, stars: Map<String, Int>, next: Lesson?, onOpen: (Lesson) -> Unit) {
    val lessons = remember(stages) { stages.flatMap { it.lessons } }
    val done = lessons.count { Curriculum.learnt(stars[it.id] ?: 0) }
    val earned = lessons.sumOf { stars[it.id] ?: 0 }
    val colors = MaterialTheme.colorScheme
    Surface(shape = RoundedCornerShape(18.dp), color = colors.primaryContainer) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f).padding(end = 12.dp)) {
                    Text(
                        when {
                            next == null -> "Hoàn thành lộ trình"
                            done == 0 -> "Bắt đầu lộ trình"
                            else -> "Tiếp theo trong lộ trình"
                        },
                        style = MaterialTheme.typography.labelMedium,
                        color = colors.onPrimaryContainer,
                    )
                    Text(
                        next?.title ?: "Thử lấy đủ 3 sao ở các bài đã học",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.onPrimaryContainer,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (next != null) Button(onClick = { onOpen(next) }) { Text(if (done == 0) "Bắt đầu" else "Học tiếp", maxLines = 1) }
            }
            LinearProgressIndicator(
                progress = { if (lessons.isEmpty()) 0f else done.toFloat() / lessons.size },
                modifier = Modifier.fillMaxWidth().padding(top = 10.dp).height(6.dp).clip(RoundedCornerShape(3.dp)),
                trackColor = colors.surface.copy(alpha = 0.5f),
            )
            Text(
                "$done/${lessons.size} bài đạt · $earned/${lessons.size * LearnProgress.MAX_STARS} sao",
                style = MaterialTheme.typography.labelMedium,
                color = colors.onPrimaryContainer,
                modifier = Modifier.padding(top = 6.dp),
            )
        }
    }
}

@Composable
private fun StageHeader(stageIndex: Int, stage: Stage, stars: Map<String, Int>, expanded: Boolean, onToggle: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val done = stage.lessons.count { Curriculum.learnt(stars[it.id] ?: 0) }
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClickLabel = if (expanded) "Thu gọn" else "Mở", onClick = onToggle)
            .padding(start = 4.dp, top = 8.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Tag(stage.level, strong = done == stage.lessons.size)
                Spacer(Modifier.width(8.dp))
                Text(
                    "$stageIndex. ${stage.title}",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (stage.summary.isNotBlank()) {
                Text(
                    stage.summary,
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
        }
        Text(
            "$done/${stage.lessons.size}",
            style = MaterialTheme.typography.labelLarge,
            color = if (done == stage.lessons.size) colors.primary else colors.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 8.dp),
        )
        Icon(if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, null, tint = colors.onSurfaceVariant)
    }
}

@Composable
private fun LessonCard(
    number: Int,
    lesson: Lesson,
    stars: Int,
    isNext: Boolean,
    pinned: Boolean,
    stageLabel: String? = null,
    onTogglePin: () -> Unit,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(16.dp)
    Surface(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .then(if (isNext) Modifier.border(1.5.dp, colors.primary, shape) else Modifier)
            .clickable(onClick = onClick),
        shape = shape,
        color = colors.surfaceContainer,
    ) {
        Row(
            Modifier.padding(start = 12.dp, top = 10.dp, bottom = 10.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier
                    .size(36.dp)
                    .background(if (Curriculum.learnt(stars)) colors.primary else colors.surfaceContainerHighest, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                when {
                    Curriculum.learnt(stars) -> Icon(Icons.Rounded.Check, "Đã đạt", Modifier.size(20.dp), tint = colors.onPrimary)
                    lesson.isLibraryPiece -> Icon(Icons.Rounded.LibraryMusic, null, Modifier.size(18.dp), tint = colors.onSurfaceVariant)
                    else -> Text("$number", style = MaterialTheme.typography.labelLarge, color = colors.onSurfaceVariant)
                }
            }
            Column(Modifier.weight(1f).padding(start = 12.dp)) {
                if (stageLabel != null) {
                    Text(
                        stageLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        lesson.title,
                        Modifier.weight(1f),
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Stars(stars, Modifier.padding(start = 6.dp), size = 15.dp)
                }
                if (lesson.goal.isNotBlank()) {
                    Text(
                        lesson.goal,
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant,
                        maxLines = 2,
                        minLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Text(
                    (if (isNext) "Học tiếp · " else "") + lesson.metaLine(),
                    style = MaterialTheme.typography.labelSmall,
                    color = if (isNext) colors.primary else colors.outline,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
            IconButton(onClick = onTogglePin, modifier = Modifier.size(48.dp)) {
                Icon(
                    imageVector = if (pinned) Icons.Rounded.PushPin else Icons.Outlined.PushPin,
                    contentDescription = if (pinned) "Bỏ ghim ${lesson.title}" else "Ghim ${lesson.title}",
                    modifier = Modifier.size(20.dp),
                    tint = if (pinned) colors.primary else colors.onSurfaceVariant,
                )
            }
        }
    }
}
