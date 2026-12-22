package com.alittlewin.pianolink.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.alittlewin.pianolink.app.PianoViewModel
import com.alittlewin.pianolink.app.TransportMode

private const val AUTO_LOW = 36
private const val AUTO_HIGH = 96

/**
 * "Đàn trực tiếp": shows what the user plays on the FP-30 (keys, pedals, chord name and a
 * rising trail of notes) over the rhythm bar. Read only: this screen never sends notes to the piano.
 */
@Composable
fun LiveScreen(vm: PianoViewModel, onPiano: () -> Unit, onSettings: () -> Unit) {
    val connection by vm.connection.collectAsStateWithLifecycle()
    val input by vm.input.collectAsStateWithLifecycle()
    var full by remember { mutableStateOf(vm.prefs.liveFullKeyboard) }
    // Auto range: starts at C2..C7 and widens to whole octaves around what was played.
    var autoLow by remember { mutableIntStateOf(AUTO_LOW) }
    var autoHigh by remember { mutableIntStateOf(AUTO_HIGH) }
    LaunchedEffect(input.version) {
        var lo = autoLow; var hi = autoHigh
        for (n in input.notes) { lo = minOf(lo, n.pitch); hi = maxOf(hi, n.pitch) }
        lo = (lo - lo % 12).coerceAtLeast(21)
        hi = (hi + (11 - hi % 12)).coerceAtMost(108)
        if (lo != autoLow) autoLow = lo
        if (hi != autoHigh) autoHigh = hi
    }
    val layout = remember(full, autoLow, autoHigh) { if (full) KeyLayout(21, 108) else KeyLayout(autoLow, autoHigh) }

    // Keep the screen awake while watching; hand the flag back to the player when leaving.
    val view = LocalView.current
    DisposableEffect(Unit) {
        view.keepScreenOn = true
        onDispose { view.keepScreenOn = vm.player.value.mode == TransportMode.PLAYING }
    }
    val size = windowSize()
    val margin = size.margin

    Column(Modifier.fillMaxSize()) {
        ScreenHeader("Đàn trực tiếp") {
            FilterChip(full, { full = !full; vm.prefs.liveFullKeyboard = full }, { Text("88 phím") })
            IconButton(onClick = { vm.clearInput(); autoLow = AUTO_LOW; autoHigh = AUTO_HIGH }) { Icon(Icons.Rounded.DeleteSweep, "Xóa vệt nốt") }
            HeaderActions(connection, onPiano, onSettings)
        }
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
            val available = maxHeight
            val keyboardHeight = if (size.short) 84.dp else (available * 0.2f).coerceIn(112.dp, 168.dp)
            Column(Modifier.fillMaxSize()) {
                // The controls scroll in what is left above the keyboard, so they can never push it out of view.
                Column(Modifier.heightIn(max = (available - keyboardHeight - 40.dp).coerceAtLeast(0.dp)).verticalScroll(rememberScrollState())
                    .padding(horizontal = margin)) {
                    RhythmBar(vm)
                    if (connection.ready && !connection.bonded) PairNotice(vm, connection, Modifier.padding(top = 8.dp))
                    if (available > 420.dp) LiveInfoPanel(input, connection.ready)
                    else Spacer(Modifier.height(8.dp))
                }
                Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    RisingNotes(input, layout, MaterialTheme.colorScheme.surfaceContainerLowest, Modifier.fillMaxSize())
                    if (input.notes.isEmpty()) Text(
                        if (connection.ready) "Đàn một nốt, vệt nốt sẽ chạy lên ở đây" else "Nối FP-30 rồi đàn, vệt nốt sẽ chạy lên ở đây",
                        Modifier.padding(24.dp), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center)
                }
                LiveKeyboard(input, layout, Modifier.fillMaxWidth().height(keyboardHeight))
            }
        }
    }
}
