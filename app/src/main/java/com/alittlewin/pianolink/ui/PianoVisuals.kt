package com.alittlewin.pianolink.ui

import android.os.SystemClock
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.alittlewin.pianolink.app.HAND_LEFT
import com.alittlewin.pianolink.app.HAND_RIGHT
import com.alittlewin.pianolink.app.LiveFrame
import com.alittlewin.pianolink.app.NoteTimeline
import com.alittlewin.pianolink.input.LiveInput
import kotlinx.coroutines.flow.StateFlow

private val BLACK = booleanArrayOf(false, true, false, true, false, false, true, false, true, false, true, false)
fun isBlack(pitch: Int) = BLACK[pitch % 12]

/** Visible key span: the piece's range widened to whole octaves (at least three; two for lessons), within A0..C8. */
class KeyLayout(val low: Int, val high: Int) {
    private val whiteIndex = IntArray(128)
    val whiteCount: Int

    init {
        var w = 0
        for (p in low..high) { whiteIndex[p] = w; if (!isBlack(p)) w++ }
        whiteCount = w
    }

    /** Left edge and width of a key, in pixels, for a keyboard [width] wide. */
    fun keyX(pitch: Int, width: Float): Pair<Float, Float> {
        val white = width / whiteCount
        return if (isBlack(pitch)) {
            val bw = white * 0.62f
            Pair(whiteIndex[pitch] * white - bw / 2, bw)
        } else Pair(whiteIndex[pitch] * white, white)
    }

    companion object {
        fun forTimeline(t: NoteTimeline?, minSpan: Int = 36): KeyLayout {
            if (t == null || t.size == 0) return KeyLayout(36, 95)
            var lo = t.lowestPitch - t.lowestPitch % 12
            var hi = t.highestPitch + (11 - t.highestPitch % 12)
            while (hi - lo + 1 < minSpan) { if (lo > 24) lo -= 12 else hi += 12 }
            return KeyLayout(lo.coerceAtLeast(21), hi.coerceAtMost(108))
        }
    }
}

/** Score position now: the last frame plus the wall time since it, scaled by the speed. */
fun LiveFrame.positionAt(nowNanos: Long): Long {
    if (!playing || wallNanos == 0L) return positionUs
    val elapsed = (nowNanos - wallNanos).coerceIn(0, 250_000_000)
    return positionUs + elapsed / 1000 * speedPermille / 1000
}

@Composable
fun Keyboard(
    live: StateFlow<LiveFrame>,
    layout: KeyLayout,
    modifier: Modifier = Modifier,
    input: StateFlow<LiveInput.Snapshot>? = null,
    /** Practice: keys the user should strike next; tinted until they are played. */
    targets: List<Int> = emptyList(),
    /** Lessons: with [fingerOf] (finger 1..5 for a notation id index, 0 = none) the lit and target keys show their finger. */
    timeline: NoteTimeline? = null,
    fingerOf: ((Int) -> Int)? = null,
    /** False hides the keys the piece plays now (note reading); the user's own keys still show. */
    lit: Boolean = true,
) {
    val frame by live.collectAsStateWithLifecycle()
    val played = input?.collectAsStateWithLifecycle()?.value
    val hands = LocalHandColors.current
    val match = MaterialTheme.colorScheme.primary
    val miss = MaterialTheme.colorScheme.tertiary
    val target = lerp(Color(0xFFF7F5EF), MaterialTheme.colorScheme.primary, 0.55f)
    val wanted = remember(targets) { BooleanArray(128).also { a -> targets.forEach { if (it in 0..127) a[it] = true } } }
    val measurer = rememberTextMeasurer()
    Canvas(modifier) {
        val keys = frame.keys
        // Keys the user presses on the piano: green when the piece has that note now, amber otherwise.
        val marker = { p: Int -> if (played != null && played.state(p) == LiveInput.KEY_HELD) (if (keys[p].toInt() != 0 || wanted[p]) match else miss) else null }
        drawKeys(layout, fill = { p -> if (wanted[p]) target else keyColor(if (lit) keys[p].toInt() else 0, hands) }, marker = marker)
        if (timeline != null && fingerOf != null) {
            val fingers = IntArray(128)
            for (i in frame.active) {
                if (i >= timeline.size) continue
                val f = fingerOf(timeline.idIndex[i])
                if (f > 0) fingers[timeline.pitch[i].toInt()] = f
            }
            if (targets.isNotEmpty()) {
                // The notes waited for start at (or right after) the held position.
                var i = timeline.upperBound(frame.positionUs - 60_000)
                val end = minOf(timeline.size, i + 48)
                while (i < end) {
                    val p = timeline.pitch[i].toInt()
                    if (wanted[p] && fingers[p] == 0) fingers[p] = fingerOf(timeline.idIndex[i])
                    i++
                }
            }
            drawFingers(layout, fingers, marker, measurer)
        }
    }
}

/** Finger digits as badges near the front edge of the keys; a key the user holds takes the marker colour. */
private fun DrawScope.drawFingers(layout: KeyLayout, fingers: IntArray, marker: (Int) -> Color?, measurer: TextMeasurer) {
    val blackHeight = size.height * 0.62f
    for (p in layout.low..layout.high) {
        val f = fingers[p]
        if (f !in 1..5) continue
        val black = isBlack(p)
        val (x, w) = layout.keyX(p, size.width)
        val r = minOf(w * (if (black) 0.44f else 0.3f), size.height * 0.15f, 13.dp.toPx())
        if (r < 5.dp.toPx()) continue
        val center = Offset(x + w / 2, if (black) blackHeight - r - 3f else size.height * 0.82f)
        val held = marker(p)
        drawCircle(held ?: if (black) Color.White else Color(0xFF1B1B1B), r, center)
        val text = measurer.measure(AnnotatedString(f.toString()),
            TextStyle(fontSize = (r * 1.3f).toSp(), fontWeight = FontWeight.Bold, color = if (held == null && black) Color(0xFF1B1B1B) else Color.White))
        drawText(text, topLeft = Offset(center.x - text.size.width / 2f, center.y - text.size.height / 2f))
    }
}

/** Draws [layout] across the whole canvas. [fill] colours a key (null = normal), [marker] adds a bar near its front edge. */
fun DrawScope.drawKeys(layout: KeyLayout, fill: (Int) -> Color?, marker: (Int) -> Color? = { null }) {
    val gap = 1.2f
    drawRect(Color(0xFF1B1B1B))
    for (p in layout.low..layout.high) {
        if (isBlack(p)) continue
        val (x, w) = layout.keyX(p, size.width)
        drawRect(fill(p) ?: Color(0xFFF7F5EF), Offset(x + gap / 2, 0f), Size(w - gap, size.height))
        marker(p)?.let { drawRoundRect(it, Offset(x + w * 0.18f, size.height * 0.74f), Size(w * 0.64f, size.height * 0.16f), CornerRadius(3f, 3f)) }
        if (p % 12 == 0 && w > 10f) {
            drawCircle(Color(0x33000000), radius = 2.2f, center = Offset(x + w / 2, size.height - 7f))
        }
    }
    val blackHeight = size.height * 0.62f
    for (p in layout.low..layout.high) {
        if (!isBlack(p)) continue
        val (x, w) = layout.keyX(p, size.width)
        val color = fill(p)?.let { lerp(it, Color.Black, 0.18f) } ?: Color(0xFF222222)
        drawRoundRect(color, Offset(x, 0f), Size(w, blackHeight), CornerRadius(2f, 2f))
        marker(p)?.let { drawRoundRect(it, Offset(x + w * 0.16f, blackHeight * 0.66f), Size(w * 0.68f, blackHeight * 0.22f), CornerRadius(2f, 2f)) }
    }
    drawRect(Color(0x55000000), Offset.Zero, Size(size.width, 2f))
}

private fun keyColor(bits: Int, hands: HandColors): Color? = when (bits) {
    0 -> null
    1 -> hands.right
    2 -> hands.left
    else -> hands.both
}

/**
 * Falling-notes view: notes move down towards the keyboard below it and light up
 * as they cross the bottom edge. Redraws every frame while playing.
 */
@Composable
fun PianoRoll(
    live: StateFlow<LiveFrame>,
    timeline: NoteTimeline,
    layout: KeyLayout,
    background: Color,
    modifier: Modifier = Modifier,
    windowUs: Long = 3_000_000,
) {
    val frame by live.collectAsStateWithLifecycle()
    var now by remember { mutableLongStateOf(SystemClock.elapsedRealtimeNanos()) }
    LaunchedEffect(frame.playing) {
        if (frame.playing) while (true) withFrameNanos { now = SystemClock.elapsedRealtimeNanos() }
    }
    val hands = LocalHandColors.current
    Canvas(modifier.fillMaxSize()) {
        drawRect(background)
        drawGuides(layout)
        val pos = frame.positionAt(now)
        val h = size.height
        val scale = h / windowUs.toFloat()
        val from = lowerOnset(timeline, pos - LONGEST_NOTE_US)
        val to = timeline.upperBound(pos + windowUs)
        for (i in from until to) {
            val end = timeline.endUs[i]
            if (end < pos) continue
            val p = timeline.pitch[i].toInt()
            if (p < layout.low || p > layout.high) continue
            val (x, w) = layout.keyX(p, size.width)
            val yBottom = h - (timeline.onUs[i] - pos) * scale
            val yTop = h - (end - pos) * scale
            val top = yTop.coerceAtLeast(-4f)
            val bottom = yBottom.coerceAtMost(h)
            if (bottom - top < 1f) continue
            val base = when (timeline.hand[i].toInt()) { HAND_RIGHT -> hands.right; HAND_LEFT -> hands.left; else -> hands.both }
            val active = timeline.onUs[i] <= pos
            val color = if (active) base else base.copy(alpha = 0.78f)
            drawRoundRect(color, Offset(x + 1f, top), Size(w - 2f, bottom - top), CornerRadius(4f, 4f))
            if (active) drawRoundRect(Color.White.copy(alpha = 0.35f), Offset(x + 1f, bottom - 3f), Size(w - 2f, 3f))
        }
    }
}

private const val LONGEST_NOTE_US = 12_000_000L

private fun lowerOnset(t: NoteTimeline, us: Long): Int {
    var lo = 0; var hi = t.size
    while (lo < hi) { val mid = (lo + hi) ushr 1; if (t.onUs[mid] < us) lo = mid + 1 else hi = mid }
    return lo
}

internal fun DrawScope.drawGuides(layout: KeyLayout) {
    for (p in layout.low..layout.high) {
        if (p % 12 != 0 && p % 12 != 5) continue
        val (x, _) = layout.keyX(p, size.width)
        val alpha = if (p % 12 == 0) 0.16f else 0.07f
        drawLine(Color.Gray.copy(alpha = alpha), Offset(x, 0f), Offset(x, size.height), strokeWidth = 1f)
    }
}
