package com.alittlewin.pianolink.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.alittlewin.pianolink.app.LatencyTest
import com.alittlewin.pianolink.app.PianoViewModel
import com.alittlewin.pianolink.learn.Curriculum
import com.alittlewin.pianolink.learn.LearnProgress
import com.alittlewin.pianolink.learn.Learner
import com.alittlewin.pianolink.learn.LearnerProfiles
import com.alittlewin.pianolink.learn.Lesson
import com.alittlewin.pianolink.learn.Stage
import com.alittlewin.pianolink.practice.LatencyEstimate

/** "Học đàn": the course from the first keys to full pieces, with the stars earned so far. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LearnScreen(vm: PianoViewModel, onConnect: () -> Unit, onOpen: (Lesson) -> Unit, onBack: () -> Unit) {
    val stages by vm.stages.collectAsStateWithLifecycle()
    val stars by vm.stars.collectAsStateWithLifecycle()
    val connection by vm.connection.collectAsStateWithLifecycle()
    var showMetronome by rememberSaveable { mutableStateOf(false) }
    var showLearners by rememberSaveable { mutableStateOf(false) }
    var showLatency by rememberSaveable { mutableStateOf(false) }
    val learner by vm.learner.collectAsStateWithLifecycle()
    val learners by vm.learners.collectAsStateWithLifecycle()
    val reviews by vm.reviews.collectAsStateWithLifecycle()
    val latencyMs by vm.latencyMs.collectAsStateWithLifecycle()
    // Reviews due by the end of today, so a lesson due this evening is offered in the morning.
    val dayEnd = remember { java.time.LocalDate.now().plusDays(1).atStartOfDay(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli() }
    val due = reviews.filter { it.dueMillis < dayEnd }.mapNotNull { r -> Curriculum.find(stages, r.lessonId)?.lesson }
    val next = Curriculum.nextUp(stages, stars)
    // Comma-joined ids of the open stages; null until the user folds one, so the stage in progress starts open.
    var openStages by rememberSaveable { mutableStateOf<String?>(null) }
    val current = stages.firstOrNull { s -> s.lessons.any { it.id == next?.id } } ?: stages.firstOrNull()
    val open = openStages?.split(',')?.filter { it.isNotEmpty() }?.toSet() ?: setOfNotNull(current?.id)

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Về thư viện") } },
                title = {
                    Column {
                        Text("Học đàn", fontWeight = FontWeight.SemiBold)
                        Text("Từ phím đầu tiên đến tác phẩm trọn vẹn", style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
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
        LazyVerticalGrid(
            columns = GridCells.Adaptive(minSize = 330.dp),
            modifier = Modifier.padding(padding).fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 24.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item(key = "tools", span = { GridItemSpan(maxLineSpan) }) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AssistChip(onClick = { showLearners = true }, label = { Text("Người học: ${learner.name}", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        leadingIcon = { Icon(Icons.Rounded.Person, null, Modifier.size(18.dp)) })
                    AssistChip(onClick = { showLatency = true },
                        label = { Text(if (latencyMs > 0) "Độ trễ Bluetooth: $latencyMs ms" else "Đo độ trễ Bluetooth", maxLines = 1) },
                        leadingIcon = { Icon(Icons.Rounded.Timer, null, Modifier.size(18.dp)) })
                }
            }
            item(key = "progress", span = { GridItemSpan(maxLineSpan) }) { ProgressCard(stages, stars, next, onOpen) }
            if (due.isNotEmpty()) {
                item(key = "review", span = { GridItemSpan(maxLineSpan) }) { ReviewCard(due, reviews.size, onOpen) }
            }
            stages.forEach { stage ->
                val expanded = stage.id in open
                item(key = "stage:${stage.id}", span = { GridItemSpan(maxLineSpan) }) {
                    StageHeader(stage, stars, expanded) {
                        openStages = (if (expanded) open - stage.id else open + stage.id).joinToString(",")
                    }
                }
                if (expanded) {
                    items(stage.lessons, key = { it.id }) { lesson ->
                        LessonCard(stage.lessons.indexOf(lesson) + 1, lesson, stars[lesson.id] ?: 0, lesson.id == next?.id) { onOpen(lesson) }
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

/** Learnt lessons due again today: playing them now keeps them in the fingers. */
@Composable
private fun ReviewCard(due: List<Lesson>, planned: Int, onOpen: (Lesson) -> Unit) {
    val colors = MaterialTheme.colorScheme
    Surface(shape = RoundedCornerShape(20.dp), color = colors.secondaryContainer) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.History, null, tint = colors.onSecondaryContainer)
                Text("Ôn tập hôm nay", Modifier.padding(start = 8.dp).weight(1f), style = MaterialTheme.typography.titleMedium,
                    color = colors.onSecondaryContainer, fontWeight = FontWeight.SemiBold)
                Text("${due.size}/$planned bài", style = MaterialTheme.typography.labelMedium, color = colors.onSecondaryContainer)
            }
            Text("Đàn lại một lần theo nhịp với cả hai tay. Đạt 2 sao thì lần ôn sau dời xa hơn (1, 3, 7, 14 rồi 30 ngày); " +
                "chưa đạt thì ôn lại vào ngày mai.", style = MaterialTheme.typography.bodySmall, color = colors.onSecondaryContainer,
                modifier = Modifier.padding(top = 4.dp, bottom = 6.dp))
            due.take(MAX_REVIEWS_SHOWN).forEach { lesson ->
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable { onOpen(lesson) }.padding(vertical = 8.dp, horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Text(lesson.title, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = colors.onSecondaryContainer,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("Ôn", style = MaterialTheme.typography.labelLarge, color = colors.primary)
                }
            }
            if (due.size > MAX_REVIEWS_SHOWN) {
                Text("Còn ${due.size - MAX_REVIEWS_SHOWN} bài nữa, sẽ hiện khi bạn ôn xong các bài trên.",
                    style = MaterialTheme.typography.labelSmall, color = colors.onSecondaryContainer)
            }
        }
    }
}

private const val MAX_REVIEWS_SHOWN = 4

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
                Text("Mỗi người có sao, bước đã qua, lịch ôn tập và kết quả luyện tập riêng.",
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
            text = { Text("Sao, các bước đã qua, lịch ôn tập và kết quả luyện tập của $name sẽ bị xóa khỏi máy này.") },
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
    val lessons = stages.flatMap { it.lessons }
    val done = lessons.count { Curriculum.learnt(stars[it.id] ?: 0) }
    val earned = lessons.sumOf { stars[it.id] ?: 0 }
    val colors = MaterialTheme.colorScheme
    Surface(shape = RoundedCornerShape(20.dp), color = colors.primaryContainer) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f).padding(end = 12.dp)) {
                    Text(
                        when {
                            next == null -> "Bạn đã đàn được theo nhịp mọi bài"
                            done == 0 -> "Bắt đầu từ bài đầu tiên"
                            else -> "Học tiếp"
                        },
                        style = MaterialTheme.typography.labelLarge, color = colors.onPrimaryContainer,
                    )
                    Text(next?.title ?: "Thử lấy đủ 3 sao ở các bài đã học", style = MaterialTheme.typography.titleLarge,
                        color = colors.onPrimaryContainer, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
                if (next != null) Button(onClick = { onOpen(next) }) { Text(if (done == 0) "Bắt đầu" else "Học tiếp", maxLines = 1) }
            }
            LinearProgressIndicator(
                progress = { if (lessons.isEmpty()) 0f else done.toFloat() / lessons.size },
                modifier = Modifier.fillMaxWidth().padding(top = 12.dp).height(6.dp).clip(RoundedCornerShape(3.dp)),
                trackColor = colors.surface.copy(alpha = 0.5f),
            )
            Text("$done/${lessons.size} bài đã đạt · $earned/${lessons.size * LearnProgress.MAX_STARS} sao",
                style = MaterialTheme.typography.labelMedium, color = colors.onPrimaryContainer, modifier = Modifier.padding(top = 6.dp))
            Text("Mỗi bài đi theo các bước: nghe mẫu, tập từng tay có chờ nốt, rồi đàn theo nhịp. " +
                "Bài đạt khi có 2 sao, tức là đàn được theo nhịp. App nghe phím bạn bấm trên FP-30 để chấm; bài nào cũng mở được.",
                style = MaterialTheme.typography.bodySmall, color = colors.onPrimaryContainer, modifier = Modifier.padding(top = 6.dp))
        }
    }
}

@Composable
private fun StageHeader(stage: Stage, stars: Map<String, Int>, expanded: Boolean, onToggle: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val done = stage.lessons.count { Curriculum.learnt(stars[it.id] ?: 0) }
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable(onClickLabel = if (expanded) "Thu gọn" else "Mở", onClick = onToggle)
        .padding(start = 4.dp, top = 10.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Tag(stage.level, strong = done == stage.lessons.size)
                Spacer(Modifier.width(8.dp))
                Text(stage.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (stage.summary.isNotBlank()) {
                Text(stage.summary, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant,
                    maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp))
            }
        }
        Text("$done/${stage.lessons.size}", style = MaterialTheme.typography.labelLarge,
            color = if (done == stage.lessons.size) colors.primary else colors.onSurfaceVariant, modifier = Modifier.padding(horizontal = 8.dp))
        Icon(if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, null, tint = colors.onSurfaceVariant)
    }
}

@Composable
private fun LessonCard(number: Int, lesson: Lesson, stars: Int, isNext: Boolean, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(16.dp)
    Surface(
        Modifier.fillMaxWidth().clip(shape)
            .then(if (isNext) Modifier.border(1.5.dp, colors.primary, shape) else Modifier)
            .clickable(onClick = onClick),
        shape = shape, color = colors.surfaceContainer,
    ) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(36.dp).background(if (Curriculum.learnt(stars)) colors.primary else colors.surfaceContainerHighest, CircleShape),
                contentAlignment = Alignment.Center) {
                when {
                    Curriculum.learnt(stars) -> Icon(Icons.Rounded.Check, "Đã đạt", Modifier.size(20.dp), tint = colors.onPrimary)
                    lesson.isLibraryPiece -> Icon(Icons.Rounded.LibraryMusic, null, Modifier.size(18.dp), tint = colors.onSurfaceVariant)
                    else -> Text("$number", style = MaterialTheme.typography.labelLarge, color = colors.onSurfaceVariant)
                }
            }
            Column(Modifier.weight(1f).padding(start = 12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(lesson.title, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Stars(stars, Modifier.padding(start = 8.dp), size = 16.dp)
                }
                if (lesson.goal.isNotBlank()) {
                    Text(lesson.goal, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant,
                        maxLines = 2, minLines = 2, overflow = TextOverflow.Ellipsis)
                }
                Text((if (isNext) "Học tiếp · " else "") + lesson.metaLine(), style = MaterialTheme.typography.labelSmall,
                    color = if (isNext) colors.primary else colors.outline, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 2.dp))
            }
        }
    }
}
