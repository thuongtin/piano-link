package com.alittlewin.pianolink.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.alittlewin.pianolink.app.PianoViewModel
import com.alittlewin.pianolink.library.ThemeMode

/** Every option that outlives one piece, in one place. The player and lesson sheets keep the ones used mid-practice. */
@Composable
fun SettingsScreen(vm: PianoViewModel, host: ScoreWebHost, onConnect: () -> Unit, onAbout: () -> Unit, onBack: () -> Unit) {
    val size = windowSize()
    val look = @Composable { LookPanel(vm); Section("Bản nhạc") { ScoreDisplaySettings(vm, host) }; AboutPanel(onAbout) }
    val piano = @Composable { PianoPanel(vm, onConnect); LearnPanel(vm) }
    Column(Modifier.fillMaxSize()) {
        ScreenHeader("Cài đặt", onBack = onBack)
        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = size.margin).navigationBarsPadding().padding(bottom = 24.dp)) {
            if (size.twoPane) Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                Column(Modifier.weight(1f)) { piano() }
                Column(Modifier.weight(1f)) { look() }
            } else { piano(); look() }
        }
    }
}

@Composable
private fun Section(title: String, content: @Composable () -> Unit) {
    SectionTitle(title, Modifier.padding(top = 8.dp))
    Panel { content() }
}

@Composable
private fun LookPanel(vm: PianoViewModel) {
    val mode by vm.themeMode.collectAsStateWithLifecycle()
    Section("Giao diện") {
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            ThemeMode.entries.forEachIndexed { i, m ->
                SegmentedButton(selected = mode == m, onClick = { vm.setThemeMode(m) },
                    shape = SegmentedButtonDefaults.itemShape(i, ThemeMode.entries.size), label = { Text(m.label, maxLines = 1) })
            }
        }
        Text("Bản nhạc luôn in mực đen trên giấy sáng để dễ đọc.", Modifier.padding(top = 8.dp), style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun PianoPanel(vm: PianoViewModel, onConnect: () -> Unit) {
    val connection by vm.connection.collectAsStateWithLifecycle()
    Section("Đàn FP-30") { ConnectionPanel(vm, connection, onConnect) }
}

@Composable
private fun LearnPanel(vm: PianoViewModel) {
    val countIn by vm.countInEnabled.collectAsStateWithLifecycle()
    val latencyMs by vm.latencyMs.collectAsStateWithLifecycle()
    val learner by vm.learner.collectAsStateWithLifecycle()
    val learners by vm.learners.collectAsStateWithLifecycle()
    var showLearners by rememberSaveable { mutableStateOf(false) }
    var showLatency by rememberSaveable { mutableStateOf(false) }
    Section("Học và luyện tập") {
        LinkRow("Người học: ${learner.name}", "Mỗi người có sao, yêu thích và lịch ôn riêng") { showLearners = true }
        SwitchRow("Đếm vào một ô nhịp", "Đếm trước khi nghe mẫu và khi tập theo nhịp", countIn, vm::setCountIn)
        LinkRow("Độ trễ Bluetooth: ${if (latencyMs > 0) "$latencyMs ms" else "chưa đo"}", "Đo một lần để app chấm nhịp công bằng hơn") { showLatency = true }
    }
    if (showLearners) LearnersDialog(learners, learner, vm::switchLearner, vm::addLearner, vm::renameLearner, vm::removeLearner) { showLearners = false }
    if (showLatency) {
        val test by vm.latencyTest.collectAsStateWithLifecycle()
        LatencyDialog(test, latencyMs, onStart = vm::startLatencyTest, onSave = { vm.saveLatency(it); showLatency = false },
            onDismiss = { vm.closeLatencyTest(); showLatency = false })
    }
}

@Composable
private fun AboutPanel(onAbout: () -> Unit) {
    Section("Về ứng dụng") { LinkRow("Nguồn nhạc và bản quyền", "Kho nhạc, giấy phép, những gì app gửi tới đàn", onAbout) }
}

@Composable
private fun LinkRow(title: String, detail: String, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick).heightIn(min = 56.dp).padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(end = 16.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(detail, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
        }
        Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = colors.onSurfaceVariant)
    }
}
