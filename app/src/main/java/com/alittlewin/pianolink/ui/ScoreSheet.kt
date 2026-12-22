package com.alittlewin.pianolink.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.alittlewin.pianolink.app.LoadedPiece
import com.alittlewin.pianolink.app.NoteTimeline
import com.alittlewin.pianolink.app.PianoViewModel
import com.alittlewin.pianolink.learn.Lesson
import com.alittlewin.pianolink.practice.PracticeMarks
import org.json.JSONArray
import org.json.JSONObject

/** The engraved score: follows the notes being played and shows practice marks. */
@Composable
internal fun ScoreSheet(vm: PianoViewModel, host: ScoreWebHost, loaded: LoadedPiece) {
    val piece = loaded.piece
    LaunchedEffect(piece.id) { host.load(piece.id, piece.scorePath!!, loaded.handsJson) }
    // Restart after each render so the first frame is pushed even while paused.
    LaunchedEffect(loaded, host.renderedId, host.renderVersion) {
        if (host.renderedId != piece.id) return@LaunchedEffect
        val t = loaded.timeline
        vm.live.collect { f ->
            val ids = LinkedHashSet<String>()
            for (i in f.active) { val k = t.idIndex[i]; if (k >= 0) ids.add(t.ids[k]) }
            val measure = if (f.measure in t.measureIdIndex.indices) t.ids.getOrNull(t.measureIdIndex[f.measure]) else null
            host.setActive(ids, measure)
        }
    }
    // What the player struck on the FP-30 while practising, drawn on the staff (nothing is sent to the piano).
    val lesson = vm.player.collectAsStateWithLifecycle().value.lesson?.lesson
    LaunchedEffect(loaded, host.renderedId, host.renderVersion, lesson) {
        if (host.renderedId != piece.id) return@LaunchedEffect
        val t = loaded.timeline
        vm.sheetMarks.collect { s -> host.setPractice(practiceJson(t, s, lesson)) }
    }
    Box(Modifier.fillMaxSize()) {
        AndroidView(
            factory = { host.detach(); host.webView },
            modifier = Modifier.fillMaxSize(),
            onRelease = { host.detach() },
        )
        val busy = !host.ready || host.loadingId == piece.id || host.renderedId != piece.id
        when {
            host.error != null -> Surface(Modifier.align(Alignment.Center).padding(24.dp), shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.errorContainer) {
                Text("Không hiển thị được bản nhạc: ${host.error}\nVẫn phát được và xem ở Piano roll.",
                    Modifier.padding(16.dp), color = MaterialTheme.colorScheme.onErrorContainer)
            }
            busy -> Surface(Modifier.align(Alignment.Center), shape = RoundedCornerShape(16.dp), tonalElevation = 4.dp,
                shadowElevation = 4.dp) {
                Row(Modifier.padding(horizontal = 20.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.width(12.dp))
                    Text(if (!host.ready) "Đang khởi động trình khắc nhạc…" else "Đang khắc bản nhạc…")
                }
            }
        }
    }
}

/** Payload of ScoreWebHost.setPractice: timeline indices turned into notation ids. */
private fun practiceJson(t: NoteTimeline, s: PracticeMarks.Snapshot, lesson: Lesson?): String {
    fun id(i: Int): String? = if (i in 0 until t.size) t.idIndex[i].takeIf { it >= 0 }?.let { t.ids.getOrNull(it) } else null
    val targets = JSONArray()
    for (i in s.targets) {
        val nid = id(i) ?: continue
        val o = JSONObject().put("id", nid).put("pitch", t.pitch[i].toInt()).put("n", i)
        val finger = if (lesson?.reading == true) 0 else lesson?.finger(t.idIndex[i]) ?: 0
        if (finger > 0) o.put("finger", finger)
        targets.put(o)
    }
    val marks = JSONArray()
    for (m in s.marks) {
        val o = JSONObject().put("seq", m.seq).put("pitch", m.pitch).put("ok", m.correct)
            .put("q", if (m.quarters < 0) -1.0 else Math.round(m.quarters * 100) / 100.0)
        id(m.note)?.let { o.put("id", it).put("ap", t.pitch[m.note].toInt()).put("n", m.note) }
        marks.put(o)
    }
    return JSONObject().put("run", s.run).put("waiting", s.waiting).put("targets", targets).put("marks", marks)
        .put("reading", lesson?.reading == true).toString()
}
