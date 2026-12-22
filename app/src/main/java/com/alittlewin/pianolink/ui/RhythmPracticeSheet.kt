package com.alittlewin.pianolink.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.alittlewin.pianolink.app.PianoViewModel
import com.alittlewin.pianolink.app.TransportMode
import com.alittlewin.pianolink.learn.Metronome
import com.alittlewin.pianolink.learn.RhythmGate
import com.alittlewin.pianolink.learn.RhythmStatus
import kotlin.math.roundToInt

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun RhythmPracticePanel(vm: PianoViewModel, expanded: Boolean, onToggle: () -> Unit, modifier: Modifier = Modifier, detailsHeight: Dp = 182.dp) {
    val rhythm = vm.rhythmPractice
    val settings by rhythm.settings.collectAsStateWithLifecycle()
    val status by rhythm.status.collectAsStateWithLifecycle()
    val beat by rhythm.beat.collectAsStateWithLifecycle()
    val connected by vm.connection.collectAsStateWithLifecycle()
    val player by vm.player.collectAsStateWithLifecycle()
    val countIn by vm.countIn.collectAsStateWithLifecycle()
    val canStart = RhythmGate.canStart(player.mode == TransportMode.IDLE, countIn != null)
    val running = status == RhythmStatus.STARTING || status == RhythmStatus.PLAYING
    Surface(
        modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainer,
    ) {
        Column(Modifier.padding(horizontal = 8.dp, vertical = 4.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically) {
                Text("Luyện theo nhịp", Modifier.weight(1f), style = MaterialTheme.typography.titleSmall,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                TextButton(onClick = onToggle) { Text(if (expanded) "Thu gọn" else "Tùy chỉnh") }
                Button(onClick = { if (running) rhythm.stop() else vm.startRhythmPractice() },
                    enabled = running || canStart) { Text(if (running) "Dừng" else "Bắt đầu") }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = { rhythm.setBpm(settings.bpm - 1) }, enabled = settings.bpm > Metronome.MIN_BPM,
                        modifier = Modifier.semantics { contentDescription = "Giảm tempo" }) { Text("−") }
                    Text("${settings.bpm} BPM", style = MaterialTheme.typography.titleMedium)
                    TextButton(onClick = { rhythm.setBpm(settings.bpm + 1) }, enabled = settings.bpm < Metronome.MAX_BPM,
                        modifier = Modifier.semantics { contentDescription = "Tăng tempo" }) { Text("+") }
                }
                Text(if (beat.index > 0) "Phách ${beat.index}/${beat.total}" else "${settings.beats} phách",
                    style = MaterialTheme.typography.labelLarge,
                    color = if (beat.index == 1) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface)
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                RhythmLevel("Nhịp", settings.click, rhythm::setClick, Modifier.weight(1f))
                RhythmLevel("Piano", settings.piano, rhythm::setPiano, Modifier.weight(1f))
            }
            Text(when (status) {
                RhythmStatus.FOCUS -> "Không có quyền phát âm thanh. Bấm Bắt đầu để thử lại."
                RhythmStatus.AUDIO_ERROR -> "Lỗi đầu ra âm thanh. Bấm Bắt đầu để thử lại."
                RhythmStatus.STARTING -> "Đang mở âm thanh…"
                RhythmStatus.PLAYING -> if (connected.ready) "Đang nhận phím FP-30" else "Chỉ phát nhịp · chưa nối FP-30"
                RhythmStatus.DISCONNECTED -> "Đã dừng vì mất kết nối FP-30."
                RhythmStatus.OFF -> if (canStart) "Dùng được máy đếm nhịp khi chưa nối đàn." else "Dừng bài nhạc hoặc chờ hết đếm vào."
            }, style = MaterialTheme.typography.bodySmall)
            if (expanded) {
                Column(Modifier.heightIn(max = detailsHeight).verticalScroll(rememberScrollState())) {
                    Slider(settings.bpm.toFloat(), { rhythm.setBpm(it.roundToInt()) },
                        valueRange = Metronome.MIN_BPM.toFloat()..Metronome.MAX_BPM.toFloat(),
                        modifier = Modifier.semantics { contentDescription = "Tempo" })
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(60, 80, 100, 120).forEach {
                            FilterChip(settings.bpm == it, { rhythm.setBpm(it) }, label = { Text("$it BPM") })
                        }
                    }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(1, 2, 3, 4, 6).forEach {
                            FilterChip(settings.beats == it, { rhythm.setBeats(it) }, label = { Text("$it phách") })
                        }
                    }
                    Text("Tự hạ âm lượng FP-30 nếu chỉ muốn nghe tiếng piano trên máy.",
                        style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
}

@Composable
private fun RhythmLevel(label: String, value: Float, onChange: (Float) -> Unit, modifier: Modifier = Modifier) {
    Column(modifier) {
        Text("$label · ${(value * 100).roundToInt()}%", style = MaterialTheme.typography.labelMedium)
        Slider(value, onChange, modifier = Modifier.semantics { contentDescription = "Âm lượng $label" })
    }
}
