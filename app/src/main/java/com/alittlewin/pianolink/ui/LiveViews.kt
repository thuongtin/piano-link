package com.alittlewin.pianolink.ui

import android.os.SystemClock
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.alittlewin.pianolink.input.ChordName
import com.alittlewin.pianolink.input.LiveInput

/** Notes rise this long from the keyboard to the top of the view. */
private const val RISE_NANOS = 6_000_000_000L
private const val MIDDLE_C = 60

@Composable
internal fun LiveInfoPanel(input: LiveInput.Snapshot, ready: Boolean, modifier: Modifier = Modifier) {
    val held = input.pitches(LiveInput.KEY_HELD)
    val sustained = input.pitches(LiveInput.KEY_SUSTAINED)
    // Name what is held; with hands off the keys, name what the pedal still keeps sounding.
    val shown = if (held.isNotEmpty()) held else sustained
    val dim = held.isEmpty()
    val label = ChordName.describe(shown)
    val scheme = MaterialTheme.colorScheme
    Column(modifier.fillMaxWidth().padding(vertical = 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    label ?: if (shown.isEmpty()) (if (ready) "Sẵn sàng" else "Chưa nối đàn") else "${shown.size} nốt",
                    style = MaterialTheme.typography.headlineMedium,
                    color = if (dim || shown.isEmpty()) scheme.onSurfaceVariant else scheme.primary,
                    maxLines = 1,
                )
                Text(
                    if (shown.isEmpty()) "Tên nốt và hợp âm sẽ hiện ở đây"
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
                Text(formatDuration(elapsedMs), style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant)
            }
        }
        Spacer(Modifier.height(6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            PedalPill("Vang", input.sustain)
            PedalPill("Giữ", input.sostenuto)
            PedalPill("Mềm", input.soft)
            Spacer(Modifier.weight(1f))
            Text("Lực", style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant)
            Level(input.lastVelocity / 127f, Modifier.width(72.dp))
            Text("${input.lastVelocity}/127", style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant,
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
            Text(name, style = MaterialTheme.typography.bodyMedium,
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
internal fun RisingNotes(input: LiveInput.Snapshot, layout: KeyLayout, background: Color, modifier: Modifier) {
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
internal fun LiveKeyboard(input: LiveInput.Snapshot, layout: KeyLayout, modifier: Modifier) {
    val hands = LocalHandColors.current
    val measurer = rememberTextMeasurer()
    val labelStyle = TextStyle(color = Color(0xFF7A7A7A), fontSize = 12.sp)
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
