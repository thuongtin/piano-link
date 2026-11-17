package com.alittlewin.pianolink.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.alittlewin.pianolink.app.LessonAward
import com.alittlewin.pianolink.app.LoadedPiece
import com.alittlewin.pianolink.app.PlayerState
import com.alittlewin.pianolink.input.ChordName
import com.alittlewin.pianolink.learn.LearnProgress
import com.alittlewin.pianolink.learn.LessonStep
import com.alittlewin.pianolink.practice.PracticeConfig
import com.alittlewin.pianolink.practice.PracticeProgress
import com.alittlewin.pianolink.practice.PracticeResult
import com.alittlewin.pianolink.practice.PracticeScore
import com.alittlewin.pianolink.practice.PracticeSession
import java.text.DateFormat
import java.util.Date

private const val RIGHT = 0b01
private const val LEFT = 0b10

fun handsLabel(hands: Int): String = when (hands) { RIGHT -> "Tay phải"; LEFT -> "Tay trái"; else -> "Hai tay" }
fun modeLabel(mode: Int): String = if (mode == PracticeSession.MODE_WAIT) "Chờ nốt" else "Theo nhịp"

/** Options for a practice run; the app keeps playing only the hand the user does not play. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun PracticeSheet(
    player: PlayerState,
    loaded: LoadedPiece,
    ready: Boolean,
    onConnect: () -> Unit,
    onSpeed: (Int) -> Unit,
    onStart: (PracticeConfig) -> Unit,
    onStop: () -> Unit,
    onDismiss: () -> Unit,
) {
    val current = player.practice
    var mode by rememberSaveable { mutableIntStateOf(current?.mode ?: PracticeSession.MODE_WAIT) }
    var hands by rememberSaveable { mutableIntStateOf(if (loaded.canSplitHands) current?.hands ?: RIGHT else 0b11) }
    var progressive by rememberSaveable { mutableStateOf(current?.progressive ?: false) }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 24.dp)) {
            Text("Luyện tập", style = MaterialTheme.typography.titleLarge)
            Text("Bạn đàn trên FP-30, app nghe phím bạn bấm và chấm điểm. Tay còn lại do app phát trên đàn như bình thường.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

            Caption("Cách tập")
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                listOf(PracticeSession.MODE_WAIT, PracticeSession.MODE_RHYTHM).forEachIndexed { i, m ->
                    SegmentedButton(selected = mode == m, onClick = { mode = m },
                        shape = SegmentedButtonDefaults.itemShape(i, 2), label = { Text(modeLabel(m)) })
                }
            }
            Text(
                if (mode == PracticeSession.MODE_WAIT) "Bài dừng ở từng nốt cho tới khi bạn bấm đúng, bấm theo thứ tự nào cũng được. Hợp để học nốt mới."
                else "Bài chạy đều theo tốc độ đã chọn; nốt đúng trong khoảng ±0,35 giây được tính, nốt bỏ qua tính là sót.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 6.dp),
            )

            Caption("Bạn đàn tay nào")
            if (loaded.canSplitHands) {
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    listOf(RIGHT, LEFT, 0b11).forEachIndexed { i, h ->
                        SegmentedButton(selected = hands == h, onClick = { hands = h },
                            shape = SegmentedButtonDefaults.itemShape(i, 3), label = { Text(handsLabel(h)) })
                    }
                }
            } else {
                Text("File này không tách được tay, bạn đàn toàn bộ và app không phát nốt nào.",
                    style = MaterialTheme.typography.bodyMedium)
            }

            Caption("Tốc độ: ${player.speedPermille / 10}%")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(500, 600, 750, 900, 1000).forEach { p ->
                    FilterChip(selected = player.speedPermille == p, onClick = { onSpeed(p) }, label = { Text("${p / 10}%") })
                }
            }
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Tăng tốc dần", style = MaterialTheme.typography.bodyLarge)
                    Text("Khi lặp một đoạn: mỗi lượt đúng từ 90% trở lên, tốc độ tăng 5% cho tới 100%.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Switch(checked = progressive, onCheckedChange = { progressive = it })
            }
            if (player.loop == null) {
                Text("Mẹo: đặt đoạn lặp (nút lặp A-B) để tập một đoạn khó nhiều lượt và xem điểm từng lượt.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 8.dp))
            }

            Spacer(Modifier.height(16.dp))
            if (!ready) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Cần nối FP-30 để app nghe được phím bạn bấm.", Modifier.weight(1f),
                        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
                    TextButton(onClick = onConnect) { Text("Kết nối") }
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.End)) {
                if (current != null) OutlinedButton(onClick = { onStop(); onDismiss() }) { Text("Tắt luyện tập") }
                Button(enabled = ready, onClick = { onStart(PracticeConfig(mode, hands, progressive)); onDismiss() }) {
                    Text(if (current != null) "Tập lại với lựa chọn này" else "Bắt đầu tập")
                }
            }
        }
    }
}

/** Live counters above the keyboard while practising. */
@Composable
fun PracticeBar(
    progress: PracticeProgress, onOptions: () -> Unit, onClose: () -> Unit,
    /** The sheet shows what to play and what went wrong next to the notes; the bar keeps only the counters. */
    hintsOnSheet: Boolean = false,
    /** Lessons: "Bước 2/5 · Tay phải · chờ nốt" instead of the mode and hands. */
    stepLabel: String? = null,
) {
    val t = progress.total
    val colors = MaterialTheme.colorScheme
    val highlight = progress.waiting && !hintsOnSheet
    Surface(color = if (highlight) colors.primaryContainer else colors.secondaryContainer) {
        Row(Modifier.fillMaxWidth().padding(start = 12.dp, end = 0.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).padding(vertical = 4.dp)) {
                val head = stepLabel ?: "${modeLabel(progress.config.mode)} · ${handsLabel(progress.config.hands)}"
                val waiting = highlight && progress.expected.isNotEmpty()
                Text(
                    if (waiting) "Đàn: " + progress.expected.joinToString(" · ") { ChordName.solfege(it) } else head,
                    style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    color = if (highlight) colors.onPrimaryContainer else colors.onSecondaryContainer,
                )
                val parts = buildList {
                    add("Đúng ${t.correct}")
                    add("Sai ${t.wrong}")
                    if (progress.config.mode == PracticeSession.MODE_RHYTHM) add("Sót ${t.missed}")
                    if (t.graded > 0) add("${t.accuracy}%")
                    progress.lastPass?.let { add("Lượt ${progress.passes}: ${it.accuracy}%") }
                }
                Text(parts.joinToString(" · "), style = MaterialTheme.typography.labelMedium, maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    color = if (highlight) colors.onPrimaryContainer else colors.onSecondaryContainer)
            }
            TextButton(onClick = onOptions) { Text("Tùy chọn") }
            IconButton(onClick = onClose) { Icon(Icons.Rounded.Close, "Tắt luyện tập") }
        }
    }
}

/** Shown when a run ends; compares with the best earlier run at the same options. */
@Composable
fun PracticeSummaryDialog(
    result: PracticeResult, history: List<PracticeResult>, onAgain: () -> Unit, onDone: () -> Unit,
    /** Lessons: the stars and step of this run, and the lesson after it once this one is learnt. */
    award: LessonAward? = null, onNext: (() -> Unit)? = null,
    /** Lessons: starts [LessonAward.next]. */
    onStep: ((LessonStep) -> Unit)? = null,
) {
    val s = result.score
    val earlier = history.filter { it.atMillis != result.atMillis && it.mode == result.mode && it.hands == result.hands }
    val best = earlier.maxOfOrNull { it.score.accuracy }
    val nextStep = award?.next?.takeIf { award.stepPassed && onStep != null }
    AlertDialog(
        onDismissRequest = onDone,
        title = {
            Text(when {
                award?.stepPassed == true -> "Đạt bước \"${award.step?.title}\""
                award?.step != null -> award.step.title
                result.complete -> "Xong một lượt"
                else -> "Kết quả luyện tập"
            })
        },
        text = {
            Column {
                if (award != null) {
                    if (award.earned > 0 || award.best > 0) Stars(maxOf(award.earned, award.best), size = 30.dp)
                    Text(lessonVerdict(result, award), style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(top = 4.dp, bottom = 10.dp))
                }
                Text("${s.accuracy}%", style = MaterialTheme.typography.displaySmall, fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary)
                Text("nốt đúng · ${modeLabel(result.mode)} · ${handsLabel(result.hands)} · tốc độ ${result.speedPermille / 10}%",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(12.dp))
                SummaryRow("Đúng", "${s.correct}")
                SummaryRow("Bấm sai", "${s.wrong}")
                if (result.mode == PracticeSession.MODE_RHYTHM) {
                    SummaryRow("Bỏ sót", "${s.missed}")
                    SummaryRow("Đúng nhịp (lệch dưới 0,12 giây)", "${s.onTimePercent}%")
                    SummaryRow("Lệch trung bình", "${s.meanOffsetMs} ms" + leanLabel(s.leanMs))
                } else {
                    SummaryRow("Hợp âm bấm ngay, không phải chờ", "${s.onTimePercent}%")
                }
                val held = s.heldOk + s.heldShort
                if (held > 0) SummaryRow("Nốt dài giữ đủ độ dài", "${s.heldOk}/$held")
                if (s.pedalBars > 0) SummaryRow("Ô nhịp thay pedal đúng lúc", "${s.pedalOk}/${s.pedalBars}")
                lengthAndPedalAdvice(s)?.let {
                    Text(it, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 8.dp))
                }
                if (best != null) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        when {
                            s.accuracy > best -> "Tốt hơn lần tốt nhất trước ($best%)."
                            s.accuracy == best -> "Bằng lần tốt nhất trước ($best%)."
                            else -> "Lần tốt nhất trước: $best%."
                        },
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
        },
        confirmButton = {
            if (nextStep != null) Button(onClick = { onStep!!(nextStep) }) { Text("Tiếp: ${nextStep.title}", maxLines = 1, overflow = TextOverflow.Ellipsis) }
            else if (onNext != null && award?.stepPassed == true) Button(onClick = onNext) { Text("Bài tiếp") }
            else Button(onClick = onAgain) { Text("Tập lại") }
        },
        dismissButton = {
            Row {
                TextButton(onClick = onDone) { Text("Xong") }
                if (nextStep != null || (onNext != null && award?.stepPassed == true)) TextButton(onClick = onAgain) { Text("Tập lại") }
                else if (onNext != null) TextButton(onClick = onNext) { Text("Bài tiếp") }
            }
        },
    )
}

/** Advice on held lengths and the pedal, when either needs work. */
private fun lengthAndPedalAdvice(s: PracticeScore): String? {
    val tips = buildList {
        val held = s.heldOk + s.heldShort
        if (held >= 3 && s.heldShort * 4 > held) {
            add("Nhiều nốt dài bị nhả phím sớm: giữ phím tới hết độ dài nốt (nốt trắng 2 phách, nốt tròn 4 phách), đếm thầm trong lúc giữ.")
        }
        if (s.pedalBars > 0 && s.pedalOk * 10 < s.pedalBars * 8) {
            add("Pedal: ở mỗi ô nhịp mới, nhấn phím trước rồi nhấc pedal lên và nhấn lại ngay trong phách đầu.")
        }
    }
    return tips.takeIf { it.isNotEmpty() }?.joinToString("\n")
}

/** " · hay trễ" / " · hay sớm" when the player leans one way by 30 ms or more. */
private fun leanLabel(leanMs: Int): String = when {
    leanMs >= 30 -> " · hay trễ"
    leanMs <= -30 -> " · hay sớm"
    else -> ""
}

/** What this lesson run means: passed or not, and what to change to pass. */
private fun lessonVerdict(result: PracticeResult, award: LessonAward): String {
    val s = result.score
    val step = award.step
    val stars = when (award.earned) {
        3 -> " 3 sao: đúng nhịp ở tốc độ gốc, bạn đã thuộc bài."
        2 -> " 2 sao: đã đàn được theo nhịp. Lên tốc độ 100% để lấy sao thứ ba."
        1 -> " 1 sao: đúng nốt. Bước theo nhịp sẽ cho sao thứ hai."
        else -> ""
    }
    val bestNote = if (award.best > award.earned) " Tốt nhất của bài: ${award.best} sao." else ""
    if (!result.complete) return "Lượt này dừng giữa chừng nên chưa tính. Đàn hết bài (không đặt đoạn lặp) để qua bước.$bestNote"
    if (award.stepPassed) {
        val then = award.next?.let { " Tiếp theo: ${it.title}." } ?: " Bạn đã qua mọi bước của bài."
        return "Bạn đã đạt bước này.$stars$then$bestNote"
    }
    if (result.mode != PracticeSession.MODE_RHYTHM) {
        return "Cần đúng từ ${LearnProgress.PASS_ACCURACY}% để qua bước này. Thử giảm tốc độ hoặc tập riêng từng tay.$bestNote"
    }
    val fixes = buildList {
        if (s.accuracy < LearnProgress.RHYTHM_ACCURACY) add("đúng nốt mới ${s.accuracy}%, cần ${LearnProgress.RHYTHM_ACCURACY}%")
        if (s.onTimePercent < LearnProgress.RHYTHM_ON_TIME) {
            add("đúng nhịp mới ${s.onTimePercent}%, cần ${LearnProgress.RHYTHM_ON_TIME}%" + when {
                s.leanMs >= 30 -> " (bạn hay đàn trễ, nghe tiếng gõ và bấm sớm hơn một chút)"
                s.leanMs <= -30 -> " (bạn hay đàn vội, chờ tiếng gõ rồi mới bấm)"
                else -> ""
            })
        }
        if (result.speedPermille < LearnProgress.RHYTHM_MIN_SPEED) add("tốc độ cần từ ${LearnProgress.RHYTHM_MIN_SPEED / 10}%")
    }
    val title = step?.title ?: "bước này"
    return if (fixes.isEmpty()) "Chưa qua $title.$bestNote"
    else "Chưa qua $title: " + fixes.joinToString("; ") + ".$stars$bestNote"
}

@Composable
private fun SummaryRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
    }
}

/** Recent results of this piece for the info sheet. */
@Composable
fun PracticeHistorySection(history: List<PracticeResult>) {
    if (history.isEmpty()) return
    HorizontalDivider(Modifier.padding(vertical = 12.dp))
    Text("Lịch sử luyện tập", style = MaterialTheme.typography.titleSmall)
    Text("Lưu trên máy này, ${history.size} lượt gần nhất.", style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant)
    val format = DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT)
    history.take(10).forEach { r ->
        Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("${r.score.accuracy}%", Modifier.width(52.dp), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
            Column(Modifier.weight(1f)) {
                Text("${modeLabel(r.mode)} · ${handsLabel(r.hands)} · ${r.speedPermille / 10}%", style = MaterialTheme.typography.bodyMedium)
                Text(format.format(Date(r.atMillis)) + " · đúng ${r.score.correct}, sai ${r.score.wrong}" +
                    (if (r.mode == PracticeSession.MODE_RHYTHM) ", sót ${r.score.missed}" else "") +
                    (if (r.complete) "" else " · dừng giữa chừng"),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun Caption(text: String) {
    Text(text, style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 16.dp, bottom = 6.dp))
}
