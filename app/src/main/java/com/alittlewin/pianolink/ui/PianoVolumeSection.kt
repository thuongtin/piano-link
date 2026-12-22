package com.alittlewin.pianolink.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeDown
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.alittlewin.pianolink.RolandParam
import com.alittlewin.pianolink.app.PianoViewModel
import com.alittlewin.pianolink.app.PianoVolume
import kotlin.math.roundToInt
import kotlinx.coroutines.delay

/** The piano's own volume: reads it when shown, explains what is missing when it cannot, and changes it on drag. */
@Composable
fun PianoVolumeSection(vm: PianoViewModel) {
    val pianoVolume by vm.pianoVolume.collectAsStateWithLifecycle()
    val connection by vm.connection.collectAsStateWithLifecycle()
    var volumeReadStalled by remember { mutableStateOf(false) }
    var volumeRefreshAttempt by remember { mutableIntStateOf(0) }
    LaunchedEffect(pianoVolume.value) {
        if (pianoVolume.value != null) volumeReadStalled = false
    }
    LaunchedEffect(connection.ready, connection.bonded, connection.pairing, volumeRefreshAttempt) {
        if (!connection.ready || connection.pairing) {
            volumeReadStalled = false
            return@LaunchedEffect
        }
        volumeReadStalled = false
        val manualRetry = volumeRefreshAttempt > 0
        if (!connection.bonded && !manualRetry) {
            // Unbonded BLE-MIDI link: probe read-only RQ1 once without writing CONNECTION=1, then explain clearly.
            vm.refreshPianoVolume(announceConnection = false, forceAnnounce = false)
            if (vm.pianoVolume.value.value == null) {
                delay(700)
                if (vm.pianoVolume.value.value == null) volumeReadStalled = true
            }
            return@LaunchedEffect
        }
        vm.refreshPianoVolume(announceConnection = manualRetry, forceAnnounce = manualRetry)
        if (vm.pianoVolume.value.value == null) {
            delay(700)
            if (vm.pianoVolume.value.value == null) {
                vm.refreshPianoVolume(announceConnection = true, forceAnnounce = false)
                delay(1000)
                if (vm.pianoVolume.value.value == null) {
                    vm.refreshPianoVolume(announceConnection = true, forceAnnounce = false)
                    delay(1000)
                    if (vm.pianoVolume.value.value == null) volumeReadStalled = true
                }
            }
        }
    }
    PianoVolumeRow(
        volume = pianoVolume,
        ready = connection.ready,
        bonded = connection.bonded,
        pairing = connection.pairing,
        pairingNotice = connection.pairingNotice,
        readStalled = volumeReadStalled,
        onPair = vm::pairConnectedPiano,
        onCancelPair = vm::cancelPianoPairing,
        onRetryRead = { volumeReadStalled = false; volumeRefreshAttempt++ },
        onChange = vm::setPianoVolume,
    )
}

@Composable
fun PianoVolumeRow(
    volume: PianoVolume,
    ready: Boolean,
    bonded: Boolean = true,
    pairing: Boolean = false,
    pairingNotice: String? = null,
    readStalled: Boolean = false,
    onPair: () -> Unit = {},
    onCancelPair: () -> Unit = {},
    onRetryRead: () -> Unit = {},
    onChange: (Int) -> Unit,
) {
    val current = volume.value
    SettingLabel(if (current == null) "Âm lượng đàn" else "Âm lượng đàn: $current")
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.AutoMirrored.Rounded.VolumeDown, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Slider(
            value = (current ?: 0).toFloat(),
            onValueChange = {
                val next = it.roundToInt()
                if (next != current) onChange(next)
            },
            valueRange = 0f..RolandParam.VOLUME_MAX.toFloat(),
            enabled = ready && current != null,
            modifier = Modifier.weight(1f).padding(horizontal = 8.dp).semantics { contentDescription = "Âm lượng đàn" },
        )
        Icon(Icons.AutoMirrored.Rounded.VolumeUp, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    val note = when {
        !ready -> "Nối FP-30 để chỉnh âm lượng."
        pairing -> pairingNotice ?: "Đang mở hộp thoại ghép đôi Bluetooth của Android cho FP-30…"
        current == null && !bonded && pairingNotice != null -> pairingNotice
        current == null && readStalled && !bonded ->
            "FP-30 đang nối chưa ghép đôi: phát nhạc vẫn chạy, nhưng đàn cần ghép đôi BLE-MIDI (qua hộp thoại Android) để gửi lại mức âm lượng."
        current == null && readStalled -> "FP-30 chưa phản hồi mức âm lượng hiện tại."
        current == null -> "Đang đọc âm lượng hiện tại từ đàn…"
        volume.limit != null && volume.limit < 4 -> "Đàn đang giới hạn âm lượng ở ${(volume.limit + 1) * 20}% (cài trên đàn)."
        else -> "Giống thanh Master Volume trong app Roland; đổi ngay trên đàn."
    }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        if (pairing) {
            CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp)
            Spacer(Modifier.width(8.dp))
        }
        Text(note, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (ready && current == null && !pairing && readStalled) {
            TextButton(onClick = onRetryRead) { Text("Đọc lại") }
        }
    }
    if (ready && current == null && !bonded) {
        Row(Modifier.fillMaxWidth().padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (pairing) {
                OutlinedButton(onClick = onCancelPair) { Text("Hủy chờ") }
            } else {
                FilledTonalButton(onClick = onPair) { Text("Ghép đôi BLE-MIDI") }
            }
        }
    }
}
