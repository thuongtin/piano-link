package com.alittlewin.pianolink.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Forward5
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOn
import androidx.compose.material.icons.rounded.Replay5
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.alittlewin.pianolink.PlaybackController
import com.alittlewin.pianolink.app.ConnectionState
import com.alittlewin.pianolink.app.HAND_LEFT
import com.alittlewin.pianolink.app.HAND_RIGHT
import com.alittlewin.pianolink.app.LoadedPiece
import com.alittlewin.pianolink.app.PianoViewModel
import com.alittlewin.pianolink.app.PlayerState
import com.alittlewin.pianolink.app.TransportMode

/** Statuses the play button, the seek bar and the piano button already show; no line is spent on them. */
private val ROUTINE_STATUS = setOf("", "Đang phát trên FP-30", PlaybackController.STATE_PAUSED, "Đã dừng", "Đã phát xong",
    "Sẵn sàng · âm thanh phát trên đàn")
private const val SPEED_STEP = 50

/** Only what needs reading: a playback message or the loop state. The piano button covers the connection. */
@Composable
internal fun PlayerNotice(player: PlayerState, connection: ConnectionState) {
    val message = player.status.takeIf { it !in ROUTINE_STATUS && (connection.ready || player.mode != TransportMode.IDLE) }
    val loop = when {
        player.loop != null -> "Lặp ${player.loop.label}"
        player.loopStartUs != null -> "Đã đặt điểm đầu. Bấm nút lặp lần nữa ở điểm cuối."
        else -> null
    }
    val text = listOfNotNull(message, loop).joinToString(" · ")
    if (text.isEmpty()) return
    val colors = MaterialTheme.colorScheme
    Surface(color = colors.surfaceContainerHigh) {
        Text(text, Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp).semantics { liveRegion = LiveRegionMode.Polite },
            style = MaterialTheme.typography.bodyMedium, color = colors.onSurface, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

/** Wide: everything on one row, so the score keeps the height. Otherwise the seek bar gets its own row. */
@Composable
internal fun PlayerControls(
    vm: PianoViewModel,
    player: PlayerState,
    loaded: LoadedPiece,
    connection: ConnectionState,
    size: WindowSize,
    onPiano: () -> Unit,
    onSettings: () -> Unit,
) {
    val live by vm.live.collectAsStateWithLifecycle()
    val play = if (size.short) 52.dp else 64.dp
    val transport = @Composable { gap: Dp -> TransportButtons(vm, player, connection, live.positionUs, play, gap, onPiano) }
    val seek = @Composable { m: Modifier -> PositionRow(vm, loaded, live.positionUs, live.measure, m) }
    Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 12.dp, vertical = if (size.short) 4.dp else 8.dp)) {
            when {
                size.twoPane -> Row(verticalAlignment = Alignment.CenterVertically) {
                    transport(0.dp)
                    seek(Modifier.weight(1f).padding(horizontal = 16.dp))
                    HandChips(vm, player, loaded)
                    Spacer(Modifier.width(12.dp))
                    SpeedStepper(vm, player, onSettings)
                }
                size.roomy -> {
                    seek(Modifier.fillMaxWidth())
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        HandChips(vm, player, loaded, Modifier.weight(1f))
                        transport(4.dp)
                        Box(Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) { SpeedStepper(vm, player, onSettings) }
                    }
                }
                else -> {
                    seek(Modifier.fillMaxWidth())
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) { transport(12.dp) }
                    Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        HandChips(vm, player, loaded, Modifier.weight(1f))
                        SpeedStepper(vm, player, onSettings)
                    }
                }
            }
        }
    }
}

/** Seek bar with the clock and the measure beside it, so nothing sits on top of the buttons. */
@Composable
private fun PositionRow(vm: PianoViewModel, loaded: LoadedPiece, positionUs: Long, measureIndex: Int, modifier: Modifier) {
    var dragging by remember { mutableStateOf(false) }
    var dragValue by remember { mutableFloatStateOf(0f) }
    val duration = loaded.durationUs.coerceAtLeast(1)
    val position = if (dragging) (dragValue * duration).toLong() else positionUs
    val measure = loaded.timeline.measureNumber.getOrNull(measureIndex)?.takeIf { it > 0 }
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.widthIn(min = 56.dp)) {
            Text(formatClock(position), style = MaterialTheme.typography.titleSmall, maxLines = 1)
            if (measure != null) Text("ô $measure", style = MaterialTheme.typography.bodySmall, maxLines = 1,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Slider(
            value = if (dragging) dragValue else (positionUs.toFloat() / duration).coerceIn(0f, 1f),
            onValueChange = { dragging = true; dragValue = it },
            onValueChangeFinished = { vm.seekTo((dragValue * duration).toLong()); dragging = false },
            modifier = Modifier.weight(1f).padding(horizontal = 8.dp).height(40.dp).semantics { contentDescription = "Vị trí trong bài" },
        )
        Text(formatClock(loaded.durationUs), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun TransportButtons(
    vm: PianoViewModel, player: PlayerState, connection: ConnectionState, positionUs: Long, playSize: Dp, gap: Dp, onPiano: () -> Unit,
) {
    val playing = player.mode == TransportMode.PLAYING
    Row(horizontalArrangement = Arrangement.spacedBy(gap), verticalAlignment = Alignment.CenterVertically) {
        val looping = player.loop != null || player.loopStartUs != null
        IconButton(onClick = vm::cycleLoop) {
            Icon(if (looping) Icons.Rounded.RepeatOn else Icons.Rounded.Repeat,
                when { player.loop != null -> "Bỏ lặp"; player.loopStartUs != null -> "Đặt điểm cuối đoạn lặp"; else -> "Đặt điểm đầu đoạn lặp" },
                tint = if (looping) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
        }
        IconButton(onClick = { vm.skip(-5_000_000) }) { Icon(Icons.Rounded.Replay5, "Lùi 5 giây") }
        // The sound comes from the piano: without it, Play leads to the connection instead of failing.
        FilledIconButton(onClick = { if (connection.ready || playing) vm.playPause() else onPiano() }, modifier = Modifier.size(playSize)) {
            if (playing) Icon(Icons.Rounded.Pause, "Tạm dừng", Modifier.size(playSize * 0.53f))
            else Icon(Icons.Rounded.PlayArrow, if (connection.ready) "Phát" else "Nối đàn để phát", Modifier.size(playSize * 0.53f))
        }
        IconButton(onClick = vm::stop, enabled = player.mode != TransportMode.IDLE || positionUs > 0 || player.waitingNext) {
            Icon(Icons.Rounded.Stop, "Dừng và về đầu bài")
        }
        IconButton(onClick = { vm.skip(5_000_000) }) { Icon(Icons.Rounded.Forward5, "Tới 5 giây") }
    }
}

@Composable
private fun SpeedStepper(vm: PianoViewModel, player: PlayerState, onSettings: () -> Unit) {
    val speed = player.speedPermille
    Stepper("${speed / 10}%", "tốc độ", { vm.setSpeed((speed - SPEED_STEP).coerceAtLeast(PlaybackController.MIN_SPEED_PERMILLE)) },
        { vm.setSpeed((speed + SPEED_STEP).coerceAtMost(PlaybackController.MAX_SPEED_PERMILLE)) },
        canMinus = speed > PlaybackController.MIN_SPEED_PERMILLE, canPlus = speed < PlaybackController.MAX_SPEED_PERMILLE, onValue = onSettings)
}

@Composable
private fun HandChips(vm: PianoViewModel, player: PlayerState, loaded: LoadedPiece, modifier: Modifier = Modifier) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        if (loaded.canSplitHands) {
            val practised = player.practice?.hands ?: 0
            HandChip("Phải", HAND_RIGHT, player.mutedHands, practised, LocalHandColors.current.right, vm)
            HandChip("Trái", HAND_LEFT, player.mutedHands, practised, LocalHandColors.current.left, vm)
        } else {
            Text("Không tách được tay", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** Whether the app plays this hand. While practising, the user's own hand is named and cannot be switched. */
@Composable
private fun HandChip(label: String, hand: Int, muted: Int, practised: Int, color: Color, vm: PianoViewModel) {
    val yours = (practised and (1 shl hand)) != 0
    val on = !yours && (muted and (1 shl hand)) == 0
    val colors = MaterialTheme.colorScheme
    val state = when { yours -> "bạn đàn"; on -> "đang bật"; else -> "đang tắt" }
    Surface(
        selected = on, onClick = { vm.toggleHand(hand) }, enabled = !yours, shape = CircleShape,
        color = if (on) colors.surfaceContainerHighest else Color.Transparent,
        contentColor = if (on || yours) colors.onSurface else colors.onSurfaceVariant,
        border = if (on) null else BorderStroke(1.dp, colors.outlineVariant),
        modifier = Modifier.semantics { contentDescription = "Tay ${label.lowercase()}"; stateDescription = state },
    ) {
        Row(Modifier.height(48.dp).padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(12.dp).background(if (on || yours) color else Color.Transparent, CircleShape).border(2.dp, color, CircleShape))
            Text(if (yours) "$label: bạn" else label, Modifier.padding(start = 8.dp), style = MaterialTheme.typography.labelLarge, maxLines = 1,
                textDecoration = if (on || yours) null else TextDecoration.LineThrough)
        }
    }
}
