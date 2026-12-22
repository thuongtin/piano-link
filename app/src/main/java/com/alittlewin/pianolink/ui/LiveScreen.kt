package com.alittlewin.pianolink.ui

import android.os.SystemClock
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.alittlewin.pianolink.app.PianoViewModel
import com.alittlewin.pianolink.app.TransportMode
import com.alittlewin.pianolink.input.ChordName
import com.alittlewin.pianolink.input.LiveInput

/** Notes rise this long from the keyboard to the top of the view. */
private const val RISE_NANOS = 6_000_000_000L
private const val MIDDLE_C = 60

/**
 * "Đàn trực tiếp": shows what the user plays on the FP-30 (keys, pedals, chord name and a
 * rising trail of notes). Read only: this screen never sends anything to the piano.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LiveScreen(vm: PianoViewModel, onConnect: () -> Unit, onBack: () -> Unit) {
    val connection by vm.connection.collectAsStateWithLifecycle()
    val input by vm.input.collectAsStateWithLifecycle()
    var rhythmExpanded by rememberSaveable { mutableStateOf(false) }
    val toggleRhythm = { rhythmExpanded = !rhythmExpanded }
    var full by remember { mutableStateOf(vm.prefs.liveFullKeyboard) }
    // Auto range: starts at C2..C7 and widens to whole octaves around what was played.
    var autoLow by remember { mutableIntStateOf(36) }
    var autoHigh by remember { mutableIntStateOf(96) }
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

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("Đàn trực tiếp", fontWeight = FontWeight.SemiBold)
                        Text(
                            when {
                                connection.ready && connection.pairing -> "Đang ghép đôi BLE-MIDI cho FP-30…"
                                connection.ready && !connection.bonded -> "Đã nối FP-30 (chưa ghép đôi) · có thể không nhận nốt từ đàn"
                                connection.ready -> "Đang nghe FP-30 · không gửi gì tới đàn"
                                else -> "Chưa nối FP-30 · không gửi gì tới đàn"
                            },
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                        )
                    }
                },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Quay lại") } },
                actions = {
                    FilterChip(
                        selected = full,
                        onClick = { full = !full; vm.prefs.liveFullKeyboard = full },
                        label = { Text("88 phím") },
                    )
                    IconButton(onClick = {
                        vm.clearInput()
                        autoLow = 36; autoHigh = 96
                    }) { Icon(Icons.Rounded.DeleteSweep, "Xóa vệt nốt") }
                },
            )
        },
    ) { padding ->
        BoxWithConstraints(Modifier.padding(padding).fillMaxSize().navigationBarsPadding()) {
            val rail = maxWidth >= 620.dp && (maxWidth > maxHeight || maxHeight < 480.dp)
            val bodyHeight = maxHeight
            val short = maxHeight < 520.dp
            val keyboardHeight = if (short) 76.dp else if (full) 96.dp else 120.dp
            val background = MaterialTheme.colorScheme.surfaceContainerLowest

            val connectionControls: @Composable () -> Unit = {
                if (!connection.ready) {
                    ConnectBanner(connection.text, connection.connecting, connection.scanning, onConnect, vm::cancelScan)
                } else if (!connection.bonded) {
                    PairBanner(
                        text = connection.pairingNotice
                            ?: "FP-30 đang nối chưa ghép đôi. Cần ghép đôi BLE-MIDI để nhận phím.",
                        pairing = connection.pairing,
                        onPair = vm::pairConnectedPiano,
                        onCancelPair = vm::cancelPianoPairing,
                    )
                }
            }
            if (rail) {
                Row(Modifier.fillMaxSize()) {
                    Column(Modifier.width(318.dp).fillMaxHeight().verticalScroll(rememberScrollState())
                        .padding(horizontal = 8.dp)) {
                        RhythmPracticePanel(vm, rhythmExpanded, toggleRhythm, detailsHeight = if (short) 170.dp else 280.dp)
                        connectionControls()
                    }
                    Column(Modifier.weight(1f).fillMaxHeight()) {
                        if (!short) InfoPanel(input, connection.ready)
                        RisingNotes(input, layout, background, Modifier.weight(1f).fillMaxWidth())
                        LiveKeyboard(input, layout, Modifier.fillMaxWidth().height(keyboardHeight))
                    }
                }
            } else {
                Column(Modifier.fillMaxSize()) {
                    // Constrain controls instead of allowing them to push the keyboard out of view.
                    val panelLimit = (bodyHeight - keyboardHeight - 32.dp).coerceAtLeast(0.dp)
                    Column(Modifier.heightIn(max = panelLimit).verticalScroll(rememberScrollState())) {
                        RhythmPracticePanel(vm, rhythmExpanded, toggleRhythm, Modifier.padding(horizontal = 8.dp))
                        connectionControls()
                        if (!short) InfoPanel(input, connection.ready)
                    }
                    RisingNotes(input, layout, background, Modifier.weight(1f).fillMaxWidth())
                    LiveKeyboard(input, layout, Modifier.fillMaxWidth().height(keyboardHeight))
                }
            }
        }
    }
}

@Composable
private fun PairBanner(text: String, pairing: Boolean, onPair: () -> Unit, onCancelPair: () -> Unit) {
    Surface(
        color = MaterialTheme.colorScheme.secondaryContainer,
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
    ) {
        Row(Modifier.padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                text,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.weight(1f),
            )
            if (pairing) {
                FilledTonalButton(onClick = onCancelPair) { Text("Hủy chờ") }
            } else {
                FilledTonalButton(onClick = onPair) { Text("Ghép đôi BLE-MIDI") }
            }
        }
    }
}

@Composable
private fun ConnectBanner(text: String, connecting: Boolean, scanning: Boolean, onConnect: () -> Unit, onCancel: () -> Unit) {
    Surface(
        color = MaterialTheme.colorScheme.errorContainer,
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
    ) {
        Row(Modifier.padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                "Chưa nhận được nốt. $text",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onErrorContainer,
                modifier = Modifier.weight(1f),
            )
            if (scanning) {
                FilledTonalButton(onClick = onCancel) { Text("Hủy quét") }
            } else {
                FilledTonalButton(onClick = onConnect, enabled = !connecting) { Text(if (connecting) "Đang nối" else "Kết nối") }
            }
        }
    }
}

@Composable
private fun InfoPanel(input: LiveInput.Snapshot, ready: Boolean) {
    val held = input.pitches(LiveInput.KEY_HELD)
    val sustained = input.pitches(LiveInput.KEY_SUSTAINED)
    // Name what is held; with hands off the keys, name what the pedal still keeps sounding.
    val shown = if (held.isNotEmpty()) held else sustained
    val dim = held.isEmpty()
    val label = ChordName.describe(shown)
    val scheme = MaterialTheme.colorScheme
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    label ?: if (shown.isEmpty()) (if (ready) "Sẵn sàng" else "Chờ kết nối") else "${shown.size} nốt",
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = if (dim || shown.isEmpty()) scheme.onSurfaceVariant else scheme.primary,
                    maxLines = 1,
                )
                Text(
                    if (shown.isEmpty()) (if (ready) "Đàn trên FP-30, nốt sẽ hiện ở đây" else "Nối FP-30 rồi đàn, nốt sẽ hiện ở đây")
                    else shown.joinToString(" · ") { ChordName.noteName(it) } + "   " +
                        shown.map { ChordName.solfege(it) }.distinct().joinToString(" "),
                    style = MaterialTheme.typography.bodyMedium,
                    color = scheme.onSurfaceVariant,
                    maxLines = 1,
                )
            }
            Column(horizontalAlignment = Alignment.End) {
                Text("${input.noteCount} nốt", style = MaterialTheme.typography.titleSmall)
                val elapsedMs = if (input.noteCount > 0) (input.lastNanos - input.firstNanos) / 1_000_000 else 0
                Text(formatDuration(elapsedMs), style = MaterialTheme.typography.labelMedium, color = scheme.onSurfaceVariant)
            }
        }
        Spacer(Modifier.height(6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            PedalPill("Vang", input.sustain)
            PedalPill("Giữ", input.sostenuto)
            PedalPill("Mềm", input.soft)
            Spacer(Modifier.weight(1f))
            Text("Lực", style = MaterialTheme.typography.labelMedium, color = scheme.onSurfaceVariant)
            Level(input.lastVelocity / 127f, Modifier.width(64.dp))
            Text("${input.lastVelocity}/127", style = MaterialTheme.typography.labelMedium, color = scheme.onSurfaceVariant,
                textAlign = TextAlign.End)
        }
    }
}

/** A pedal indicator; the bar shows how far it is down (the FP-30 sends half-pedal values for Vang). */
@Composable
private fun PedalPill(name: String, value: Int) {
    val down = value >= 64
    val scheme = MaterialTheme.colorScheme
    Surface(
        color = if (down) scheme.secondaryContainer else scheme.surfaceContainerHigh,
        shape = RoundedCornerShape(50),
        modifier = Modifier.semantics { contentDescription = "Pedal $name: ${if (down) "đang đạp" else "nhả"}" },
    ) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(name, style = MaterialTheme.typography.labelMedium,
                color = if (down) scheme.onSecondaryContainer else scheme.onSurfaceVariant,
                fontWeight = if (down) FontWeight.SemiBold else FontWeight.Normal)
            Level(value / 127f, Modifier.width(32.dp))
        }
    }
}

@Composable
private fun Level(fraction: Float, modifier: Modifier) {
    val scheme = MaterialTheme.colorScheme
    Box(modifier.height(4.dp).clip(RoundedCornerShape(2.dp)).background(scheme.outlineVariant)) {
        Box(Modifier.fillMaxHeight().fillMaxWidth(fraction.coerceIn(0f, 1f)).background(scheme.primary))
    }
}

/** Left hand below middle C, right hand from it: the same colours the player uses for the score. */
private fun handColor(pitch: Int, hands: HandColors) = if (pitch < MIDDLE_C) hands.left else hands.right

private fun strength(velocity: Int) = 0.4f + 0.6f * (velocity.coerceIn(0, 127) / 127f)

/**
 * Notes appear at the keyboard edge when a key goes down, grow while it is held and
 * then float up and away. Animates only while something is on screen.
 */
@Composable
private fun RisingNotes(input: LiveInput.Snapshot, layout: KeyLayout, background: Color, modifier: Modifier) {
    var now by remember { mutableLongStateOf(SystemClock.elapsedRealtimeNanos()) }
    LaunchedEffect(input.version) {
        while (true) {
            val t = withFrameNanos { SystemClock.elapsedRealtimeNanos() }
            now = t
            if (input.notes.none { it.held() || t - it.offNanos < RISE_NANOS }) break
        }
    }
    val hands = LocalHandColors.current
    Canvas(modifier) {
        drawRect(background)
        drawGuides(layout)
        val h = size.height
        val perNano = h / RISE_NANOS.toFloat()
        for (n in input.notes) {
            if (n.pitch < layout.low || n.pitch > layout.high) continue
            val top = h - (now - n.onNanos) * perNano
            val bottom = if (n.held()) h else h - (now - n.offNanos) * perNano
            if (bottom <= 0f) continue
            val (x, w) = layout.keyX(n.pitch, size.width)
            val y = top.coerceAtLeast(-4f)
            val height = (bottom - y).coerceAtLeast(3f)
            val color = handColor(n.pitch, hands).copy(alpha = strength(n.velocity))
            drawRoundRect(color, Offset(x + 1f, y), Size(w - 2f, height), CornerRadius(4f, 4f))
            if (n.held()) drawRoundRect(Color.White.copy(alpha = 0.35f), Offset(x + 1f, h - 3f), Size(w - 2f, 3f))
        }
    }
}

@Composable
private fun LiveKeyboard(input: LiveInput.Snapshot, layout: KeyLayout, modifier: Modifier) {
    val hands = LocalHandColors.current
    val measurer = rememberTextMeasurer()
    val labelStyle = TextStyle(color = Color(0xFF7A7A7A), fontSize = 9.sp)
    val white = Color(0xFFF7F5EF)
    Canvas(modifier.semantics { contentDescription = "Bàn phím piano" }) {
        drawKeys(layout, fill = { p ->
            when (input.state(p)) {
                LiveInput.KEY_HELD -> lerp(white, handColor(p, hands), strength(input.velocity(p)))
                LiveInput.KEY_SUSTAINED -> lerp(white, handColor(p, hands), 0.28f)
                else -> null
            }
        })
        // Octave labels on the C keys when there is room.
        val keyWidth = size.width / layout.whiteCount
        if (keyWidth >= 14f) {
            for (p in layout.low..layout.high) {
                if (p % 12 != 0) continue
                val text = measurer.measure(ChordName.noteName(p), labelStyle)
                val (x, w) = layout.keyX(p, size.width)
                if (text.size.width > w) continue
                drawText(text, topLeft = Offset(x + (w - text.size.width) / 2, size.height - text.size.height - 12f))
            }
        }
    }
}
