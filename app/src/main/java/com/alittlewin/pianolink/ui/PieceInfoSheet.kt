package com.alittlewin.pianolink.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.dp
import com.alittlewin.pianolink.app.LoadedPiece
import com.alittlewin.pianolink.practice.PracticeResult
import kotlinx.coroutines.flow.first

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun InfoSheet(loaded: LoadedPiece, history: List<PracticeResult>, onDelete: (() -> Unit)?, onDismiss: () -> Unit) {
    val piece = loaded.piece
    val uri = LocalUriHandler.current
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 24.dp).padding(bottom = 24.dp)) {
            Text(piece.title, style = MaterialTheme.typography.titleLarge)
            if (piece.subtitle().isNotEmpty()) Text(piece.subtitle(), style = MaterialTheme.typography.bodyMedium)
            Spacer(Modifier.height(12.dp))
            InfoRow("Tác giả", piece.composerLine + (lifeYears(piece.composerDates)?.let { " ($it)" } ?: ""))
            piece.attributedTo?.let { InfoRow("Từng được gán cho", it) }
            piece.year?.let { InfoRow("Năm", it) }
            keyVietnamese(piece.key, piece.keyEstimated)?.let { InfoRow("Giọng", it) }
            piece.meter?.let { InfoRow("Nhịp", it) }
            piece.tempoBpm?.let { InfoRow("Tempo", "$it nhịp/phút (theo bản nhạc)") }
            InfoRow("Thời lượng", formatClock(loaded.durationUs) + (loaded.variantName?.let { if (it == "repeat") " · có nhắc lại" else " · không nhắc lại" } ?: ""))
            piece.measures?.let { InfoRow("Số ô nhịp", "$it") }
            InfoRow("Số nốt", "${loaded.timeline.size}")
            piece.maxNotesPerSecond?.let { InfoRow("Mật độ đỉnh", "$it nốt/giây · ${piece.density.label.lowercase()}") }
            InfoRow("Tách tay", when (piece.handSource) {
                "explicit" -> "Theo đánh dấu tay trong bản nhạc"
                "staff" -> "Theo khuông (khuông trên tay phải, khuông dưới tay trái)"
                "track-hint" -> "Theo tên track trong file MIDI"
                else -> if (loaded.canSplitHands) "Ước lượng theo cao độ trung bình của track" else "Không tách được"
            })
            if (piece.tracks.isNotEmpty()) InfoRow("Track", piece.tracks.joinToString { (it.name ?: "Track ${it.index}") + " (${it.notes})" })
            if (loaded.performance.droppedMessages > 0) {
                InfoRow("An toàn", "Đã bỏ ${loaded.performance.droppedMessages} message không phải nốt/pedal (Program Change, CC âm lượng, SysEx…)")
            }
            HorizontalDivider(Modifier.padding(vertical = 12.dp))
            InfoRow("Nguồn", piece.provider)
            InfoRow("Giấy phép", piece.license)
            piece.arranger?.let { InfoRow("Người soạn", it) }
            if (piece.moods.isNotEmpty()) InfoRow("Tâm trạng", piece.moods.joinToString { it.label })
            Text(piece.attribution, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row {
                piece.sourceUrl?.let { url -> TextButton(onClick = { runCatching { uri.openUri(url) } }) { Text("Mở trang nguồn") } }
                piece.licenseUrl?.let { url -> TextButton(onClick = { runCatching { uri.openUri(url) } }) { Text("Xem giấy phép") } }
            }
            PracticeHistorySection(history)
            if (onDelete != null) {
                var confirm by remember { mutableStateOf(false) }
                TextButton(onClick = { if (confirm) onDelete() else confirm = true }) {
                    Text(if (confirm) "Bấm lần nữa để xóa" else "Xóa khỏi Nhạc của tôi", color = MaterialTheme.colorScheme.error)
                }
            }
        }
    }
}

@Composable
private fun InfoRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
        Text(label, Modifier.width(152.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
    }
}

/** "1756/01/27/-1791/12/05/" -> "1756 - 1791". */
fun lifeYears(dates: String?): String? {
    if (dates == null) return null
    val years = Regex("(?<![0-9])([0-9]{4})").findAll(dates).map { it.value }.toList()
    return when (years.size) { 0 -> null; 1 -> years[0]; else -> "${years.first()} - ${years.last()}" }
}
