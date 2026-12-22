package com.alittlewin.pianolink.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.alittlewin.pianolink.RolandParam
import com.alittlewin.pianolink.app.ConnectionState
import com.alittlewin.pianolink.app.CountIn
import com.alittlewin.pianolink.app.PianoViewModel
import com.alittlewin.pianolink.app.PlayerState
import com.alittlewin.pianolink.learn.LearnFilter
import com.alittlewin.pianolink.learn.LearnProgress
import com.alittlewin.pianolink.learn.Lesson
import com.alittlewin.pianolink.learn.LessonRef
import com.alittlewin.pianolink.learn.LessonSteps
import com.alittlewin.pianolink.learn.Metronome
import com.alittlewin.pianolink.practice.PracticeConfig
import kotlin.math.roundToInt

/** A metronome: the body, the base line and the pendulum. */
val MetronomeIcon: ImageVector by lazy {
    ImageVector.Builder("Metronome", 24.dp, 24.dp, 24f, 24f).apply {
        val stroke = SolidColor(Color.Black)
        path(stroke = stroke, strokeLineWidth = 2f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
            moveTo(9.5f, 3f); lineTo(14.5f, 3f); lineTo(19f, 21f); lineTo(5f, 21f); close()
        }
        path(stroke = stroke, strokeLineWidth = 2f, strokeLineCap = StrokeCap.Round) { moveTo(6.3f, 16f); lineTo(17.7f, 16f) }
        path(stroke = stroke, strokeLineWidth = 2f, strokeLineCap = StrokeCap.Round) { moveTo(12f, 16f); lineTo(17.5f, 5.5f) }
    }.build()
}

@Composable
fun Stars(count: Int, modifier: Modifier = Modifier, size: Dp = 18.dp) {
    Row(modifier.semantics(mergeDescendants = true) { contentDescription = "$count trên ${LearnProgress.MAX_STARS} sao" }) {
        repeat(LearnProgress.MAX_STARS) { i ->
            val on = i < count
            Icon(if (on) Icons.Rounded.Star else Icons.Rounded.StarBorder, null, Modifier.size(size),
                tint = if (on) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.outlineVariant)
        }
    }
}

fun lessonHandsLabel(hands: Int): String = LearnFilter.handsLabel(hands)

/** "Đô trưởng · 4/4 · 60 nhịp/phút · Tay phải"; library pieces have no fixed numbers here. */
fun Lesson.metaLine(): String =
    if (isLibraryPiece) "Tác phẩm trong thư viện · tập như một bài học"
    else listOfNotNull(keyName, meter, bpm?.let { tempoLabel(it, meter) }, lessonHandsLabel(hands)).joinToString(" · ")

/** Compound meters (6/8, 9/8, 12/8) are felt in dotted quarters; the stored tempo counts quarters. */
private fun tempoLabel(quarterBpm: Int, meter: String?): String {
    val parts = meter?.split("/")
    val count = parts?.getOrNull(0)?.trim()?.toIntOrNull() ?: 0
    val compound = parts?.getOrNull(1)?.trim() == "8" && count >= 6 && count % 3 == 0
    return if (compound) "${quarterBpm * 2 / 3} nhịp/phút (đen chấm dôi)" else "$quarterBpm nhịp/phút"
}

/** The lesson card of the player: what to learn, the tips, and the steps from listening to playing in time. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun LessonSheet(
    ref: LessonRef,
    player: PlayerState,
    stars: Int,
    /** Keys of the steps passed in this lesson. */
    done: Set<String>,
    favorite: Boolean,
    connection: ConnectionState,
    canClick: Boolean,
    countIn: Boolean,
    onToggleFavorite: () -> Unit,
    onPiano: () -> Unit,
    onSpeed: (Int) -> Unit,
    onClick: (Boolean) -> Unit,
    onCountIn: (Boolean) -> Unit,
    onRun: (PracticeConfig?) -> Unit,
    onMore: () -> Unit,
    onNext: ((Lesson) -> Unit)?,
    onDismiss: () -> Unit,
) {
    val lesson = ref.lesson
    val colors = MaterialTheme.colorScheme
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 24.dp).padding(bottom = 24.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f).padding(end = 8.dp)) {
                    Text("${ref.stage.title} · Bài ${ref.number}", style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(lesson.title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.semantics { heading() })
                }
                Stars(stars, size = 24.dp)
                FavoriteButton(favorite, lesson.title, onToggleFavorite)
            }
            if (lesson.goal.isNotBlank()) Text(lesson.goal, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(top = 8.dp))
            lesson.tips.forEach { tip ->
                Row(Modifier.padding(top = 6.dp)) {
                    Box(Modifier.padding(top = 9.dp, end = 12.dp).size(6.dp).background(colors.primary, CircleShape))
                    Text(tip, style = MaterialTheme.typography.bodyMedium)
                }
            }

            SettingLabel("Các bước", Modifier.padding(bottom = 4.dp))
            if (!connection.ready) NeedPiano("Nối FP-30 để app phát mẫu trên đàn và nghe phím bạn bấm.", onPiano)
            val steps = LessonSteps.of(lesson)
            val next = LessonSteps.next(steps, done)
            steps.forEachIndexed { i, step ->
                val passed = step.key in done
                val isNext = step === next
                val ink = if (isNext) colors.onPrimaryContainer else colors.onSurface
                Surface(Modifier.fillMaxWidth().padding(vertical = 4.dp), shape = MaterialTheme.shapes.medium,
                    color = if (isNext) colors.primaryContainer else colors.surfaceContainerHigh, contentColor = ink) {
                    Row(Modifier.heightIn(min = 64.dp).padding(horizontal = 14.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(32.dp).background(if (passed) colors.primary else colors.surfaceContainerHighest, CircleShape),
                            contentAlignment = Alignment.Center) {
                            if (passed) Icon(Icons.Rounded.Check, "Đã đạt", Modifier.size(20.dp), tint = colors.onPrimary)
                            else Text("${i + 1}", style = MaterialTheme.typography.titleSmall, color = colors.onSurfaceVariant)
                        }
                        Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
                            Text(step.title, style = MaterialTheme.typography.titleSmall)
                            Text(step.detail, style = MaterialTheme.typography.bodyMedium, color = ink.copy(alpha = 0.85f))
                        }
                        // Without the piano no step can run: the notice above carries the one button that helps.
                        if (connection.ready) {
                            val label = if (step.config == null) "Nghe" else if (passed) "Tập lại" else "Tập"
                            val run = { onRun(step.config); onDismiss() }
                            if (isNext) Button(onClick = run, modifier = Modifier.heightIn(min = 48.dp)) { Text(label) }
                            else OutlinedButton(onClick = run, modifier = Modifier.heightIn(min = 48.dp)) { Text(label) }
                        }
                    }
                }
            }
            Text("Một bước đạt khi đàn hết bài, không đặt đoạn lặp. Sao chỉ tính khi đàn đủ các tay của bài.",
                style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp))

            val bpm = lesson.bpm?.let { " · ${(it * player.speedPermille / 1000f).roundToInt()} nhịp/phút" }.orEmpty()
            SettingLabel("Tốc độ: ${player.speedPermille / 10}%$bpm")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(500, 600, 750, 900, 1000).forEach { p ->
                    FilterChip(selected = player.speedPermille == p, onClick = { onSpeed(p) }, label = { Text("${p / 10}%") })
                }
            }
            if (canClick) {
                SwitchRow("Gõ nhịp trên máy này", "Tiếng tích ở mỗi phách khi bài chạy, phát ở loa của máy.", player.click, onClick)
                SwitchRow("Đếm vào một ô nhịp", "Đếm trước khi nghe mẫu và khi tập theo nhịp.", countIn, onCountIn)
            }

            Row(Modifier.fillMaxWidth().padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = { onDismiss(); onMore() }, contentPadding = PaddingValues(horizontal = 8.dp)) { Text("Cách tập khác") }
                Spacer(Modifier.weight(1f))
                val following = ref.next
                if (following != null && onNext != null) {
                    FilledTonalButton(onClick = { onDismiss(); onNext(following) }, modifier = Modifier.heightIn(min = 48.dp)) { Text("Bài tiếp", maxLines = 1) }
                }
            }
        }
    }
}

/** Why the buttons below need the piano, with the button that fixes it. */
@Composable
internal fun NeedPiano(text: String, onPiano: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Surface(Modifier.fillMaxWidth().padding(vertical = 8.dp), shape = MaterialTheme.shapes.medium, color = colors.secondaryContainer) {
        Row(Modifier.padding(start = 16.dp, end = 12.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(text, Modifier.weight(1f).padding(end = 12.dp), style = MaterialTheme.typography.bodyMedium, color = colors.onSecondaryContainer)
            Button(onClick = onPiano, modifier = Modifier.heightIn(min = 48.dp)) { Text("Nối đàn") }
        }
    }
}

/** The count before a run: a large beat number over the score. */
@Composable
fun CountInOverlay(count: CountIn, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    Surface(modifier.semantics { contentDescription = "Đếm vào ${count.beat} trên ${count.of}" }, shape = RoundedCornerShape(28.dp),
        color = colors.primaryContainer, shadowElevation = 6.dp) {
        Column(Modifier.padding(horizontal = 36.dp, vertical = 16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text("${count.beat}", style = MaterialTheme.typography.displayLarge, fontWeight = FontWeight.Bold, color = colors.onPrimaryContainer)
            BeatDots(count.of, count.beat)
            Text("Chuẩn bị", style = MaterialTheme.typography.labelLarge, color = colors.onPrimaryContainer, modifier = Modifier.padding(top = 6.dp))
        }
    }
}

@Composable
private fun BeatDots(beats: Int, current: Int) {
    val colors = MaterialTheme.colorScheme
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        repeat(beats) { i ->
            val on = i + 1 == current
            Box(Modifier.size(if (i == 0) 14.dp else 10.dp)
                .background(if (on) colors.primary else colors.outlineVariant, CircleShape))
        }
    }
}

private fun tempoName(bpm: Int): String = when {
    bpm < 60 -> "Largo · rất chậm"
    bpm < 76 -> "Adagio · chậm"
    bpm < 108 -> "Andante · vừa phải"
    bpm < 120 -> "Moderato · hơi nhanh"
    bpm < 156 -> "Allegro · nhanh"
    bpm < 176 -> "Vivace · rất nhanh"
    else -> "Presto · cực nhanh"
}

/**
 * Two metronomes: the app's own click on this device, and the FP-30's built-in one.
 * The piano part only reads when it opens; it writes when the user presses a button here.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun MetronomeSheet(vm: PianoViewModel, onConnect: () -> Unit, onDismiss: () -> Unit) {
    val state by vm.metronome.state.collectAsStateWithLifecycle()
    val piano by vm.pianoMetronome.collectAsStateWithLifecycle()
    val connection by vm.connection.collectAsStateWithLifecycle()
    val player by vm.player.collectAsStateWithLifecycle()
    val colors = MaterialTheme.colorScheme
    LaunchedEffect(connection.ready) { if (connection.ready) vm.refreshPianoMetronome() }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 24.dp).padding(bottom = 24.dp)) {
            Text("Máy đếm nhịp", style = MaterialTheme.typography.titleLarge)

            Text("Trên máy này", style = MaterialTheme.typography.titleSmall, color = colors.primary, modifier = Modifier.padding(top = 12.dp))
            Row(Modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center) {
                FilledTonalIconButton(onClick = { vm.metronome.setBpm(state.bpm - 1) }) { Icon(Icons.Rounded.Remove, "Giảm tempo") }
                Column(Modifier.width(168.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("${state.bpm}", style = MaterialTheme.typography.displayMedium)
                    Text("nhịp/phút", style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant)
                    Text(tempoName(state.bpm), style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant, maxLines = 1)
                }
                FilledTonalIconButton(onClick = { vm.metronome.setBpm(state.bpm + 1) }) { Icon(Icons.Rounded.Add, "Tăng tempo") }
            }
            var drag by remember(state.bpm) { mutableFloatStateOf(state.bpm.toFloat()) }
            Slider(
                value = drag,
                onValueChange = { drag = it.roundToInt().toFloat() },
                onValueChangeFinished = { vm.metronome.setBpm(drag.roundToInt()) },
                valueRange = Metronome.MIN_BPM.toFloat()..Metronome.MAX_BPM.toFloat(),
                modifier = Modifier.semantics { contentDescription = "Tempo" },
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.Center) {
                listOf(2, 3, 4, 6).forEach { b ->
                    FilterChip(selected = state.beats == b, onClick = { vm.metronome.setBeats(b) }, label = { Text("$b phách") })
                }
                val pieceBpm = player.loaded?.piece?.tempoBpm?.let { (it * player.speedPermille / 1000f).roundToInt() }
                    ?.takeIf { it in Metronome.MIN_BPM..Metronome.MAX_BPM }
                if (pieceBpm != null && pieceBpm != state.bpm) {
                    AssistChip(onClick = { vm.metronome.setBpm(pieceBpm) }, label = { Text("Theo bài đang mở: $pieceBpm") })
                }
            }
            Row(Modifier.fillMaxWidth().padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) { BeatDots(state.beats, state.beat) }
                Button(onClick = vm.metronome::toggle) {
                    Icon(if (state.running) Icons.Rounded.Stop else Icons.Rounded.PlayArrow, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(if (state.running) "Dừng" else "Bắt đầu")
                }
            }
            Text("Tiếng tích phát ở loa máy này theo âm lượng media. Muốn nghe cả tiếng piano và chỉnh riêng từng phần, mở Đàn trực tiếp.",
                style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp))

            HorizontalDivider(Modifier.padding(vertical = 14.dp))
            Text("Trên đàn FP-30", style = MaterialTheme.typography.titleSmall, color = colors.primary)
            if (!connection.ready) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Nối FP-30 để điều khiển máy đếm nhịp có sẵn của đàn.", Modifier.weight(1f),
                        style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
                    TextButton(onClick = onConnect) { Text("Kết nối") }
                }
            } else {
                Row(Modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(when (piano.on) { true -> "Đàn đang gõ nhịp"; false -> "Đàn đang tắt gõ nhịp"; null -> "Chưa đọc được trạng thái" },
                            style = MaterialTheme.typography.bodyLarge)
                        Text(piano.tempo?.let { "Tempo trên đàn: $it" } ?: "Chưa đọc được tempo của đàn",
                            style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                    }
                    FilledTonalButton(onClick = vm::togglePianoMetronome) {
                        Text(when (piano.on) { true -> "Tắt trên đàn"; false -> "Bật trên đàn"; null -> "Bật / tắt" }, maxLines = 1)
                    }
                }
                val sendBpm = state.bpm.coerceIn(RolandParam.TEMPO_MIN, RolandParam.TEMPO_MAX)
                OutlinedButton(onClick = { vm.sendPianoTempo(sendBpm) }, enabled = piano.tempo != sendBpm, modifier = Modifier.padding(top = 6.dp)) {
                    Text(if (piano.tempo == sendBpm) "Đàn đã ở tempo $sendBpm" else "Gửi tempo $sendBpm sang đàn", maxLines = 1)
                }
                val level = piano.volume
                var levelDrag by remember(level) { mutableFloatStateOf((level ?: 0).toFloat()) }
                Text(if (level == null) "Độ to tiếng gõ trên đàn" else "Độ to tiếng gõ trên đàn: ${levelDrag.roundToInt()}",
                    style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 10.dp))
                Slider(
                    value = levelDrag,
                    onValueChange = { levelDrag = it.roundToInt().toFloat() },
                    onValueChangeFinished = { vm.setPianoMetronomeVolume(levelDrag.roundToInt()) },
                    valueRange = 0f..RolandParam.METRONOME_VOLUME_MAX.toFloat(),
                    steps = RolandParam.METRONOME_VOLUME_MAX - 1,
                    enabled = level != null,
                    modifier = Modifier.semantics { contentDescription = "Độ to tiếng gõ trên đàn" },
                )
                Text("App chỉ gửi lệnh tới đàn khi bạn bấm nút hoặc thả thanh trượt ở phần này, rồi đọc lại để hiển thị đúng. " +
                    "Loại nhịp (2/4, 3/4…) chỉnh trên đàn.",
                    style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
            }
            Spacer(Modifier.height(8.dp))
            Button(onClick = onDismiss, modifier = Modifier.align(Alignment.End)) { Text("Xong") }
        }
    }
}
