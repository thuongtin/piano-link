package com.alittlewin.pianolink.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.BluetoothConnected
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.alittlewin.pianolink.app.ConnectionState
import com.alittlewin.pianolink.app.PianoViewModel

/** The state of the piano in one word, or the next thing to do about it. Not connected is normal, so it is never red. */
@Composable
fun PianoButton(connection: ConnectionState, onClick: () -> Unit, modifier: Modifier = Modifier, compact: Boolean = false) {
    val colors = MaterialTheme.colorScheme
    val busy = connection.connecting || connection.scanning || connection.pairing
    val label = when {
        connection.pairing -> "Đang ghép đôi"
        connection.ready && !connection.bonded -> "Ghép đôi"
        connection.ready -> "FP-30"
        connection.scanning -> "Đang tìm"
        connection.connecting -> "Đang nối"
        else -> "Nối đàn"
    }
    val container = if (connection.ready && connection.bonded) colors.primaryContainer else colors.surfaceContainerHighest
    val ink = if (connection.ready && connection.bonded) colors.onPrimaryContainer else colors.onSurface
    Surface(onClick = onClick, shape = CircleShape, color = container, contentColor = ink,
        modifier = modifier.heightIn(min = 48.dp).semantics { contentDescription = "Kết nối đàn: ${connection.text}"; role = Role.Button }) {
        Row(Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            if (busy) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = ink)
            else Icon(if (connection.ready) Icons.Rounded.BluetoothConnected else Icons.Rounded.Bluetooth, null, Modifier.size(20.dp))
            // Compact keeps the words only while there is something to do.
            if (!compact || !connection.ready) {
                Spacer(Modifier.width(8.dp))
                Text(label, style = MaterialTheme.typography.labelLarge, maxLines = 1)
            }
        }
    }
}

/** Everything about the piano in one place: state, next step, search, pairing, and its volume once connected. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ConnectionSheet(vm: PianoViewModel, onConnect: () -> Unit, onDismiss: () -> Unit) {
    val connection by vm.connection.collectAsStateWithLifecycle()
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 24.dp).padding(bottom = 24.dp)) {
            ConnectionPanel(vm, connection, onConnect)
        }
    }
}

@Composable
fun ConnectionPanel(vm: PianoViewModel, connection: ConnectionState, onConnect: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val volume by vm.pianoVolume.collectAsStateWithLifecycle()
    val busy = connection.connecting || connection.scanning
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(when {
                connection.ready && connection.bonded -> "Đã nối FP-30"
                connection.ready -> "Đã nối, chưa ghép đôi"
                connection.scanning -> "Đang tìm FP-30…"
                connection.connecting -> "Đang nối FP-30…"
                else -> "Chưa nối đàn"
            }, style = MaterialTheme.typography.titleLarge, modifier = Modifier.semantics { heading() })
            Text(if (connection.ready && connection.bonded) "Âm thanh phát trên đàn, app nghe được phím bạn bấm." else connection.text,
                style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp))
        }
        Spacer(Modifier.width(16.dp))
        when {
            connection.ready -> Unit
            connection.scanning -> OutlinedButton(onClick = vm::cancelScan) { Text("Hủy tìm") }
            busy -> CircularProgressIndicator(Modifier.size(28.dp), strokeWidth = 3.dp)
            else -> Button(onClick = onConnect, modifier = Modifier.heightIn(min = 48.dp)) { Text("Nối đàn") }
        }
    }
    if (!connection.ready) {
        Column(Modifier.padding(top = 20.dp)) {
            Text("Nếu chưa thấy đàn", style = MaterialTheme.typography.titleSmall)
            listOf(
                "Bật đàn FP-30 và Bluetooth của máy này, để hai máy gần nhau.",
                "Đóng app khác đang nối đàn, ví dụ app của Roland. FP-30 chỉ nối một máy một lúc.",
                "Bấm Nối đàn lần nữa. Khi Android hỏi quyền Thiết bị ở gần, chọn Cho phép.",
            ).forEachIndexed { i, step ->
                Row(Modifier.padding(top = 8.dp)) {
                    Text("${i + 1}.", Modifier.width(24.dp), style = MaterialTheme.typography.bodyMedium, color = colors.primary)
                    Text(step, style = MaterialTheme.typography.bodyMedium)
                }
            }
            Text("Chưa nối đàn vẫn xem được bản nhạc và dùng máy đếm nhịp.", style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant, modifier = Modifier.padding(top = 12.dp))
        }
        return
    }
    // The volume section offers pairing itself while the volume is unknown.
    if (!connection.bonded && volume.value != null) PairNotice(vm, connection, Modifier.padding(top = 16.dp))
    PianoVolumeSection(vm)
}

/** Connected without pairing: the app can play, but the piano may keep its keys to itself. */
@Composable
fun PairNotice(vm: PianoViewModel, connection: ConnectionState, modifier: Modifier = Modifier) {
    Surface(modifier.fillMaxWidth(), color = MaterialTheme.colorScheme.secondaryContainer, shape = MaterialTheme.shapes.medium) {
        Row(Modifier.padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(connection.pairingNotice ?: "FP-30 đang nối chưa ghép đôi. Cần ghép đôi BLE-MIDI để nhận phím.",
                Modifier.weight(1f).padding(end = 8.dp), style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSecondaryContainer)
            if (connection.pairing) OutlinedButton(onClick = vm::cancelPianoPairing) { Text("Hủy chờ") }
            else Button(onClick = vm::pairConnectedPiano) { Text("Ghép đôi") }
        }
    }
}
