package com.alittlewin.pianolink.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.alittlewin.pianolink.app.PianoViewModel
import com.alittlewin.pianolink.app.TransportMode
import com.alittlewin.pianolink.learn.Metronome
import com.alittlewin.pianolink.learn.RhythmGate
import com.alittlewin.pianolink.learn.RhythmStatus
import kotlin.math.roundToInt

private val BEATS = listOf(1, 2, 3, 4, 6)
private val TEMPOS = listOf(60, 80, 100, 120)

/** "Luyện theo nhịp" on one line: start, tempo, beats, the running beat. The mixer folds away when it starts. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun RhythmBar(vm: PianoViewModel, modifier: Modifier = Modifier) {
    val rhythm = vm.rhythmPractice
    val settings by rhythm.settings.collectAsStateWithLifecycle()
    val status by rhythm.status.collectAsStateWithLifecycle()
    val beat by rhythm.beat.collectAsStateWithLifecycle()
    val connection by vm.connection.collectAsStateWithLifecycle()
    val player by vm.player.collectAsStateWithLifecycle()
    val countIn by vm.countIn.collectAsStateWithLifecycle()
    val canStart = RhythmGate.canStart(player.mode == TransportMode.IDLE, countIn != null)
    val running = status == RhythmStatus.STARTING || status == RhythmStatus.PLAYING
    var mixer by rememberSaveable { mutableStateOf(false) }
    // Starting shows the whole keyboard again; the mixer can still be opened while the beat runs.
    LaunchedEffect(running) { if (running) mixer = false }
    val colors = MaterialTheme.colorScheme

    Surface(modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large, color = colors.surfaceContainer) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
            val start = @Composable {
                when {
                    running -> FilledTonalButton(onClick = vm::stopRhythmPractice, modifier = Modifier.height(56.dp)) {
                        Icon(Icons.Rounded.Stop, null); Spacer(Modifier.width(8.dp)); Text("Dừng nhịp", style = MaterialTheme.typography.titleSmall)
                    }
                    else -> Button(onClick = { if (canStart) vm.startRhythmPractice() else vm.stopPlaybackAndStartRhythm() }, modifier = Modifier.height(56.dp)) {
                        Icon(Icons.Rounded.PlayArrow, null); Spacer(Modifier.width(8.dp))
                        Text(if (canStart) "Bắt đầu nhịp" else "Dừng bài và bắt đầu", style = MaterialTheme.typography.titleSmall)
                    }
                }
            }
            val tempo = @Composable {
                Stepper("${settings.bpm} BPM", "tempo", { rhythm.setBpm(settings.bpm - 1) }, { rhythm.setBpm(settings.bpm + 1) },
                    canMinus = settings.bpm > Metronome.MIN_BPM, canPlus = settings.bpm < Metronome.MAX_BPM, valueWidth = 88.dp,
                    onValue = { mixer = !mixer })
                BeatsMenu(settings.beats, rhythm::setBeats)
            }
            val volume = @Composable {
                FilterChip(mixer, { mixer = !mixer }, { Text("Âm lượng") }, leadingIcon = { Icon(Icons.AutoMirrored.Rounded.VolumeUp, null, Modifier.size(18.dp)) },
                    modifier = Modifier.height(48.dp))
            }
            if (windowSize().width >= 900.dp) {
                FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp),
                    itemVerticalAlignment = Alignment.CenterVertically) { start(); BeatDots(settings.beats, beat.index, 30.dp); tempo(); volume() }
            } else {
                // Upright there is room to give the beat its own space, so it reads from the bench.
                Row(verticalAlignment = Alignment.CenterVertically) {
                    start()
                    Box(Modifier.weight(1f), contentAlignment = Alignment.Center) { BeatDots(settings.beats, beat.index, 40.dp) }
                }
                FlowRow(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp),
                    itemVerticalAlignment = Alignment.CenterVertically) { tempo(); volume() }
            }
            statusText(status, connection.ready, canStart)?.let { (text, problem) ->
                Text(text, Modifier.padding(top = 8.dp), style = MaterialTheme.typography.bodyMedium,
                    color = if (problem) colors.error else colors.onSurfaceVariant)
            }
            if (mixer) {
                Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                    RhythmLevel("Nhịp", settings.click, rhythm::setClick, Modifier.weight(1f))
                    RhythmLevel("Piano", settings.piano, rhythm::setPiano, Modifier.weight(1f))
                }
                Text("Tempo", style = MaterialTheme.typography.labelLarge)
                Slider(settings.bpm.toFloat(), { rhythm.setBpm(it.roundToInt()) },
                    valueRange = Metronome.MIN_BPM.toFloat()..Metronome.MAX_BPM.toFloat(),
                    modifier = Modifier.semantics { contentDescription = "Tempo" })
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TEMPOS.forEach { FilterChip(settings.bpm == it, { rhythm.setBpm(it) }, { Text("$it BPM") }) }
                }
                Text("Piano ở đây là tiếng phát trên máy này. Hạ âm lượng FP-30 nếu chỉ muốn nghe tiếng trên máy.",
                    Modifier.padding(top = 4.dp), style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
            }
        }
    }
}

/** What needs saying about the rhythm, and whether it is a problem. Null when the bar already says it all. */
private fun statusText(status: RhythmStatus, connected: Boolean, canStart: Boolean): Pair<String, Boolean>? = when (status) {
    RhythmStatus.FOCUS -> "App khác đang giữ âm thanh. Bấm Bắt đầu nhịp để thử lại." to true
    RhythmStatus.AUDIO_ERROR -> "Lỗi đầu ra âm thanh. Bấm Bắt đầu nhịp để thử lại." to true
    RhythmStatus.DISCONNECTED -> "Đã dừng vì mất kết nối FP-30." to true
    RhythmStatus.STARTING -> "Đang mở âm thanh…" to false
    RhythmStatus.PLAYING -> if (connected) null else "Chỉ phát nhịp, chưa nối FP-30." to false
    RhythmStatus.OFF -> when {
        !canStart -> "Đang phát một bài. Nhịp sẽ dừng bài đó và giữ chỗ đang phát." to false
        !connected -> "Nhịp chạy được cả khi chưa nối đàn." to false
        else -> null
    }
}

/** The bar in dots: the current beat fills, the first one is larger and in the accent colour. */
@Composable
private fun BeatDots(beats: Int, current: Int, first: Dp) {
    val colors = MaterialTheme.colorScheme
    Row(Modifier.height(48.dp).semantics(mergeDescendants = true) { contentDescription = if (current > 0) "Phách $current trên $beats" else "$beats phách" },
        horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        for (i in 1..beats) {
            val on = i == current
            val fill = when { !on -> colors.surfaceContainerHighest; i == 1 -> colors.primary; else -> colors.onSurface }
            Box(Modifier.size(if (i == 1) first else first * 0.8f).background(fill, CircleShape), contentAlignment = Alignment.Center) {
                Text("$i", style = MaterialTheme.typography.labelMedium,
                    color = when { !on -> colors.onSurfaceVariant; i == 1 -> colors.onPrimary; else -> colors.surface })
            }
        }
    }
}

@Composable
private fun BeatsMenu(beats: Int, onBeats: (Int) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        FilterChip(false, { open = true }, { Text("$beats phách") }, trailingIcon = { Icon(Icons.Rounded.ArrowDropDown, null) },
            modifier = Modifier.height(48.dp).semantics { contentDescription = "Số phách trong ô nhịp: $beats" })
        DropdownMenu(open, { open = false }) {
            BEATS.forEach { n ->
                DropdownMenuItem({ Text("$n phách", style = MaterialTheme.typography.bodyLarge) }, { open = false; onBeats(n) },
                    trailingIcon = { if (n == beats) Icon(Icons.Rounded.Check, "Đang chọn") }, modifier = Modifier.heightIn(min = 48.dp))
            }
        }
    }
}

@Composable
private fun RhythmLevel(label: String, value: Float, onChange: (Float) -> Unit, modifier: Modifier = Modifier) {
    Column(modifier) {
        Text("$label · ${(value * 100).roundToInt()}%", style = MaterialTheme.typography.labelLarge)
        Slider(value, onChange, modifier = Modifier.semantics { contentDescription = "Âm lượng $label" })
    }
}
