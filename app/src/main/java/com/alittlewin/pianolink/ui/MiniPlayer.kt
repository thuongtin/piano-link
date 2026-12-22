package com.alittlewin.pianolink.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.alittlewin.pianolink.app.PianoViewModel
import com.alittlewin.pianolink.app.TransportMode

/** The open piece, one tap from its score, with Play (or the way to get the piano connected). */
@Composable
fun MiniPlayer(vm: PianoViewModel, onPiano: () -> Unit, onShowPlayer: () -> Unit) {
    val player by vm.player.collectAsStateWithLifecycle()
    val live by vm.live.collectAsStateWithLifecycle()
    val connection by vm.connection.collectAsStateWithLifecycle()
    val loaded = player.loaded
    val colors = MaterialTheme.colorScheme
    val margin = windowSize().margin
    Surface(color = colors.surfaceContainer, modifier = Modifier.fillMaxWidth()) {
        Column {
            val duration = loaded?.durationUs ?: 0
            if (duration > 0) {
                LinearProgressIndicator(
                    progress = { (live.positionUs.toFloat() / duration).coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth().height(3.dp),
                    trackColor = colors.outlineVariant,
                    gapSize = 0.dp,
                    drawStopIndicator = {},
                )
            } else LinearProgressIndicator(Modifier.fillMaxWidth().height(3.dp))
            Row(
                Modifier.fillMaxWidth().clickable(onClickLabel = "Mở bản nhạc", onClick = onShowPlayer)
                    .heightIn(min = 64.dp).padding(start = margin, end = margin - 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f).padding(vertical = 6.dp)) {
                    Text(loaded?.piece?.title ?: player.error ?: "Đang mở…", maxLines = 1, overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.titleSmall)
                    if (loaded != null) Text(
                        "${loaded.piece.composerLine} · ${formatClock(live.positionUs)} / ${formatClock(loaded.durationUs)}",
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant,
                    )
                }
                Spacer(Modifier.width(12.dp))
                // Without the piano there is nothing to play on: Play then opens the connection instead of doing nothing.
                val canPlay = connection.ready || player.mode == TransportMode.PLAYING
                FilledIconButton(onClick = { if (canPlay) vm.playPause() else onPiano() }, enabled = loaded != null, modifier = Modifier.size(48.dp)) {
                    if (player.mode == TransportMode.PLAYING) Icon(Icons.Rounded.Pause, "Tạm dừng")
                    else Icon(Icons.Rounded.PlayArrow, if (canPlay) "Phát" else "Nối đàn để phát")
                }
            }
        }
    }
}
