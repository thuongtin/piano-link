package com.alittlewin.pianolink.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.alittlewin.pianolink.PlaybackController
import com.alittlewin.pianolink.app.PianoViewModel
import com.alittlewin.pianolink.app.PlayerState
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun PlaybackSettingsSheet(vm: PianoViewModel, host: ScoreWebHost, player: PlayerState, onMetronome: () -> Unit, onDismiss: () -> Unit) {
    val loaded = player.loaded
    var speed by remember(player.speedPermille) { mutableFloatStateOf(player.speedPermille / 1000f) }
    var velocity by remember(player.velocityPercent) { mutableFloatStateOf(player.velocityPercent.toFloat()) }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 24.dp).padding(bottom = 24.dp)) {
            Text("Cài đặt phát", style = MaterialTheme.typography.titleLarge)

            SettingLabel("Tốc độ: ${(speed * 100).roundToInt()}%")
            Slider(
                value = speed,
                onValueChange = { speed = (it * 20).roundToInt() / 20f },
                onValueChangeFinished = { vm.setSpeed((speed * 1000).roundToInt()) },
                valueRange = PlaybackController.MIN_SPEED_PERMILLE / 1000f..PlaybackController.MAX_SPEED_PERMILLE / 1000f,
                modifier = Modifier.semantics { contentDescription = "Tốc độ" },
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(500, 750, 1000, 1250).forEach { p ->
                    FilterChip(selected = player.speedPermille == p, onClick = { vm.setSpeed(p) }, label = { Text("${p / 10}%") })
                }
            }

            SettingLabel("Lực nhấn: ${velocity.roundToInt()}%")
            Slider(
                value = velocity,
                onValueChange = { velocity = ((it / 5).roundToInt() * 5).toFloat() },
                onValueChangeFinished = { vm.setVelocity(velocity.roundToInt()) },
                valueRange = 50f..150f,
                modifier = Modifier.semantics { contentDescription = "Lực nhấn" },
            )
            Text("Tốc độ và lực nhấn chỉ áp dụng trong ứng dụng, không đổi cài đặt của đàn.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

            PianoVolumeSection(vm)

            HorizontalDivider(Modifier.padding(vertical = 12.dp))
            if (vm.canClick) {
                SwitchRow("Gõ nhịp trên máy này", "Tiếng tích ở mỗi phách khi bài chạy, phát ở loa của máy này", player.click) { vm.setClick(it) }
            }
            if (loaded?.piece?.hasSheet == true) {
                if (loaded.availableVariants.size > 1) {
                    SwitchRow("Chơi các đoạn nhắc lại", "Theo dấu nhắc lại trong bản nhạc (${formatDuration(loaded.piece.durationMs)} so với ${formatDuration(loaded.piece.durationNoRepeatMs)})",
                        player.repeats) { vm.setRepeats(it) }
                }
            } else if (loaded?.usesPedal == true) {
                SwitchRow("Gửi pedal trong file MIDI", "Pedal vang, mềm, sostenuto (CC 64, 67, 66)", player.pedal) { vm.setPedal(it) }
            }
            if (loaded?.piece?.hasSheet == true) ScoreDisplaySettings(vm, host)
            FilledTonalButton(onClick = onMetronome, modifier = Modifier.padding(top = 12.dp).heightIn(min = 48.dp)) {
                Icon(MetronomeIcon, null, Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
                Text("Máy đếm nhịp")
            }
        }
    }
}

/** How scores look; the same choices appear in the player and in the app settings. */
@Composable
internal fun ScoreDisplaySettings(vm: PianoViewModel, host: ScoreWebHost) {
    var tint by remember { mutableStateOf(vm.prefs.handTint) }
    var follow by remember { mutableStateOf(vm.prefs.followScore) }
    var scale by remember { mutableIntStateOf(vm.prefs.sheetScale) }
    SwitchRow("Tô màu tay trái và tay phải", null, tint) { tint = it; vm.prefs.handTint = it; host.setTint(it) }
    SwitchRow("Tự cuộn theo nốt đang phát", "Vuốt bản nhạc sẽ tạm dừng tự cuộn 4 giây", follow) {
        follow = it; vm.prefs.followScore = it; host.setFollow(it)
    }
    SettingLabel("Cỡ bản nhạc: $scale")
    Slider(
        value = scale.toFloat(),
        onValueChange = { scale = it.roundToInt() },
        onValueChangeFinished = { vm.prefs.sheetScale = scale; host.setScale(scale) },
        valueRange = 20f..70f,
        modifier = Modifier.semantics { contentDescription = "Cỡ bản nhạc" },
    )
}
