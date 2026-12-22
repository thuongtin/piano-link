package com.alittlewin.pianolink.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.alittlewin.pianolink.app.LatencyTest
import com.alittlewin.pianolink.app.PianoViewModel
import com.alittlewin.pianolink.learn.Learner
import com.alittlewin.pianolink.learn.LearnerProfiles
import com.alittlewin.pianolink.practice.LatencyEstimate

/** Who is learning: switch, add, rename, or delete a learner together with their progress. */
@Composable
internal fun LearnersDialog(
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
                Text("Mỗi người có sao, bài tập yêu thích, bước đã qua, lịch ôn tập và kết quả luyện tập riêng.",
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
            text = { Text("Sao, bài tập yêu thích, các bước đã qua, lịch ôn tập và kết quả luyện tập của $name sẽ bị xóa khỏi máy này.") },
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
internal fun LatencyDialog(test: LatencyTest?, savedMs: Int, onStart: () -> Unit, onSave: (Int) -> Unit, onDismiss: () -> Unit) {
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

