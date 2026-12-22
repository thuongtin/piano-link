package com.alittlewin.pianolink.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.VolumeDown
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Forward5
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOn
import androidx.compose.material.icons.rounded.Replay5
import androidx.compose.material.icons.rounded.QueueMusic
import androidx.compose.material.icons.rounded.School
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.material3.OutlinedButton
import com.alittlewin.pianolink.learn.Curriculum
import com.alittlewin.pianolink.learn.Lesson
import com.alittlewin.pianolink.learn.LessonSteps
import com.alittlewin.pianolink.app.NoteTimeline
import com.alittlewin.pianolink.practice.PracticeMarks
import org.json.JSONArray
import org.json.JSONObject
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.alittlewin.pianolink.PlaybackController
import com.alittlewin.pianolink.RolandParam
import com.alittlewin.pianolink.app.ConnectionState
import com.alittlewin.pianolink.app.HAND_LEFT
import com.alittlewin.pianolink.library.UserLibrary
import com.alittlewin.pianolink.app.HAND_RIGHT
import com.alittlewin.pianolink.app.LoadedPiece
import com.alittlewin.pianolink.app.PianoViewModel
import com.alittlewin.pianolink.app.PianoVolume
import com.alittlewin.pianolink.app.PlayQueue
import com.alittlewin.pianolink.app.PlayerState
import com.alittlewin.pianolink.app.TransportMode
import com.alittlewin.pianolink.practice.PracticeResult
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

private enum class View { SHEET, ROLL }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlayerScreen(vm: PianoViewModel, host: ScoreWebHost, onConnect: () -> Unit, onBack: () -> Unit) {
    val stars by vm.stars.collectAsStateWithLifecycle()
    val stepsDone by vm.steps.collectAsStateWithLifecycle()
    val award by vm.lessonAward.collectAsStateWithLifecycle()
    val countIn by vm.countIn.collectAsStateWithLifecycle()
    val countInEnabled by vm.countInEnabled.collectAsStateWithLifecycle()
    var showLesson by rememberSaveable { mutableStateOf(false) }
    var showMetronome by rememberSaveable { mutableStateOf(false) }
    // The lesson card opens by itself once per lesson, when its score is ready.
    var introducedLesson by rememberSaveable { mutableStateOf<String?>(null) }
    val player by vm.player.collectAsStateWithLifecycle()
    val connection by vm.connection.collectAsStateWithLifecycle()
    val favorites by vm.favorites.collectAsStateWithLifecycle()
    val pinnedLessons by vm.pinnedLessons.collectAsStateWithLifecycle()
    val pinnedSet = remember(pinnedLessons) { pinnedLessons.toSet() }
    val loaded = player.loaded
    var view by rememberSaveable { mutableStateOf(View.SHEET) }
    var showSettings by rememberSaveable { mutableStateOf(false) }
    var showInfo by rememberSaveable { mutableStateOf(false) }
    var showPractice by rememberSaveable { mutableStateOf(false) }
    val practice by vm.practice.collectAsStateWithLifecycle()
    val summary by vm.practiceSummary.collectAsStateWithLifecycle()
    val history by vm.practiceHistory.collectAsStateWithLifecycle()
    val queue by vm.queue.collectAsStateWithLifecycle()
    val pieces by vm.pieces.collectAsStateWithLifecycle()
    val hasSheet = loaded?.piece?.hasSheet == true
    val lesson = player.lesson
    // Note reading needs the staff: the piano roll would show where each key is.
    val readingRun = practice != null && lesson?.lesson?.reading == true
    val shown = if (!hasSheet) View.ROLL else if (readingRun) View.SHEET else view
    val exercise = lesson != null && !lesson.lesson.isLibraryPiece
    val layout = remember(loaded, exercise) { KeyLayout.forTimeline(loaded?.timeline, if (exercise) 24 else 36) }
    LaunchedEffect(lesson?.lesson?.id, loaded?.piece?.id) {
        val id = lesson?.lesson?.id
        if (id != null && loaded != null && introducedLesson != id) { introducedLesson = id; showLesson = true }
    }
    // Landscape on a phone or a small tablet: every row of chrome costs score lines, so pack the controls.
    val window = LocalWindowInfo.current.containerSize
    val compact = with(LocalDensity.current) { window.width > window.height && window.height.toDp() < 720.dp }
    // Tablets: the Bản nhạc / Piano roll switch fits in the top bar, so it does not cost a row.
    val wide = with(LocalDensity.current) { window.width.toDp() >= 600.dp }
    val switchInBar = (compact || wide) && hasSheet

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, if (lesson != null) "Về Học đàn" else "Về thư viện") } },
                title = {
                    Column {
                        Text(loaded?.piece?.title ?: "Đang mở…", maxLines = 1, overflow = TextOverflow.Ellipsis,
                            style = MaterialTheme.typography.titleMedium)
                        loaded?.piece?.let {
                            Text(listOf(it.composerLine, it.subtitle()).filter(String::isNotEmpty).joinToString(" · "),
                                maxLines = 1, overflow = TextOverflow.Ellipsis,
                                style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                },
                actions = {
                    loaded?.piece?.let { piece ->
                        if (lesson != null) {
                            LessonFavoriteButton(
                                favorite = lesson.lesson.id in pinnedSet,
                                onClick = { vm.togglePinLesson(lesson.lesson.id) },
                            )
                        } else if (piece.kind != Lesson.KIND) {
                            val fav = piece.id in favorites
                            IconButton(onClick = { vm.toggleFavorite(piece.id) }) {
                                Icon(if (fav) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                                    if (fav) "Bỏ yêu thích" else "Yêu thích",
                                    tint = if (fav) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                        IconButton(onClick = { showInfo = true }) { Icon(Icons.Rounded.Info, "Thông tin bản nhạc") }
                    }
                    if (switchInBar) {
                        SingleChoiceSegmentedButtonRow(Modifier.padding(horizontal = 8.dp)) {
                            View.entries.forEachIndexed { i, v ->
                                SegmentedButton(
                                    selected = shown == v,
                                    onClick = { view = v },
                                    shape = SegmentedButtonDefaults.itemShape(i, View.entries.size),
                                    icon = {},
                                    label = { Text(if (v == View.SHEET) "Bản nhạc" else "Piano roll", maxLines = 1) },
                                )
                            }
                        }
                    }
                    if (loaded != null) {
                        val on = player.practice != null
                        if (lesson != null) IconButton(onClick = { showMetronome = true }) { Icon(MetronomeIcon, "Máy đếm nhịp") }
                        IconButton(onClick = { if (lesson != null) showLesson = true else showPractice = true }) {
                            Icon(Icons.Rounded.School, if (lesson != null) "Các bước của bài học" else if (on) "Tùy chọn luyện tập" else "Luyện tập",
                                tint = if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    IconButton(onClick = { showSettings = true }) { Icon(Icons.Rounded.Tune, "Cài đặt phát") }
                },
            )
        },
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize()) {
            if (hasSheet && !switchInBar) {
                PrimaryTabRow(selectedTabIndex = shown.ordinal) {
                    Tab(selected = shown == View.SHEET, onClick = { view = View.SHEET }, text = { Text("Bản nhạc") })
                    Tab(selected = shown == View.ROLL, onClick = { view = View.ROLL }, text = { Text("Piano roll") })
                }
            }
            Box(Modifier.weight(1f).fillMaxWidth()) {
                when {
                    loaded == null -> CenterMessage(player.error ?: "Đang mở bản nhạc…", busy = player.error == null)
                    shown == View.SHEET -> ScoreSheet(vm, host, loaded)
                    else -> PianoRoll(vm.live, loaded.timeline, layout, MaterialTheme.colorScheme.surfaceContainerLowest)
                }
                if (loaded != null && player.loadingId != null) {
                    CircularProgressIndicator(Modifier.align(Alignment.Center))
                }
                countIn?.let { CountInOverlay(it, Modifier.align(Alignment.Center)) }
                val resumeAt = player.resumedFromUs
                if (loaded != null && resumeAt != null && player.mode == TransportMode.IDLE) {
                    ResumeBanner(resumeAt, onRestart = vm::restartFromTop, onDismiss = vm::dismissResume,
                        modifier = Modifier.align(Alignment.BottomCenter).padding(12.dp))
                }
            }
            if (loaded != null) {
                // Lessons: taller keys, so the finger numbers on them are easy to read.
                val keys = when {
                    exercise -> if (compact) 64.dp else 104.dp
                    compact -> if (shown == View.ROLL) 56.dp else 40.dp
                    shown == View.ROLL -> 72.dp
                    else -> 52.dp
                }
                val reading = readingRun
                practice?.let {
                    val stepLabel = lesson?.let { ref ->
                        val all = LessonSteps.of(ref.lesson)
                        val at = all.indexOfFirst { s -> s.config?.mode == it.config.mode && s.config.hands == it.config.hands }
                        if (at < 0) null else "Bước ${at + 1}/${all.size} · ${all[at].title}"
                    }
                    PracticeBar(it, onOptions = { if (lesson != null) showLesson = true else showPractice = true }, onClose = vm::stopPractice,
                        hintsOnSheet = (shown == View.SHEET && host.error == null) || reading, stepLabel = stepLabel)
                }
                queue?.let { q ->
                    val next = if (q.hasNext) pieces.firstOrNull { it.id == q.ids[q.index + 1] }?.title else null
                    QueueBar(q, next, onNext = vm::skipNext, onClose = vm::clearQueue)
                }
                // Note reading: while the user plays, the keys give nothing away; the staff is the only guide.
                Keyboard(vm.live, layout, Modifier.fillMaxWidth().height(keys), input = vm.input,
                    targets = if (reading) emptyList() else practice?.expected.orEmpty(),
                    timeline = if (exercise && !reading) loaded.timeline else null,
                    fingerOf = if (exercise && !reading) lesson!!.lesson::finger else null, lit = !reading)
                Controls(vm, player, loaded, connection, onConnect, vm::cancelScan, compact, wide) { showSettings = true }
            }
        }
    }

    if (showSettings) SettingsSheet(vm, host, player, onMetronome = { showSettings = false; showMetronome = true }) { showSettings = false }
    if (showMetronome) MetronomeSheet(vm, onConnect) { showMetronome = false }
    if (showLesson && lesson != null && loaded != null) {
        LessonSheet(
            ref = lesson, player = player, stars = stars[lesson.lesson.id] ?: 0, done = stepsDone[lesson.lesson.id].orEmpty(),
            favorite = lesson.lesson.id in pinnedSet, ready = connection.ready,
            canClick = vm.canClick, countIn = countInEnabled,
            onToggleFavorite = { vm.togglePinLesson(lesson.lesson.id) }, onConnect = onConnect,
            onSpeed = vm::setSpeed, onClick = vm::setClick, onCountIn = vm::setCountIn, onRun = vm::startRun,
            onMore = { showPractice = true }, onNext = vm::openLesson,
        ) { showLesson = false }
    }
    if (showPractice && loaded != null) {
        PracticeSheet(player, loaded, connection.ready, onConnect, onSpeed = vm::setSpeed, onStart = vm::beginPractice,
            onStop = vm::stopPractice) { showPractice = false }
    }
    summary?.let { result ->
        val next = lesson?.next?.takeIf { Curriculum.learnt(stars[lesson.lesson.id] ?: 0) }
        PracticeSummaryDialog(result, history, onAgain = vm::practiceAgain, onDone = vm::dismissPracticeSummary,
            award = award?.takeIf { it.lessonId == lesson?.lesson?.id },
            onNext = next?.let { n -> { vm.dismissPracticeSummary(); vm.openLesson(n) } },
            onStep = { step -> vm.dismissPracticeSummary(); vm.startRun(step.config) })
    }
    if (showInfo && loaded != null) {
        val mine = loaded.piece.kind == UserLibrary.KIND
        InfoSheet(loaded, history, onDelete = if (mine) ({ showInfo = false; vm.deleteMine(loaded.piece.id); onBack() }) else null) { showInfo = false }
    }
}

/** The list being played (Phát tất cả / Ngẫu nhiên): where we are, what comes next, skip and leave it. */
@Composable
private fun QueueBar(queue: PlayQueue, nextTitle: String?, onNext: () -> Unit, onClose: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Surface(color = colors.surfaceContainerHigh) {
        Row(Modifier.fillMaxWidth().height(40.dp).padding(start = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(if (queue.shuffled) Icons.Rounded.Shuffle else Icons.Rounded.QueueMusic,
                if (queue.shuffled) "Ngẫu nhiên" else "Phát tất cả", Modifier.size(18.dp), tint = colors.primary)
            Spacer(Modifier.width(8.dp))
            Text(
                buildString {
                    append(queue.label)
                    append(if (nextTitle != null) " · Tiếp: $nextTitle" else " · Bài cuối")
                },
                style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            IconButton(onClick = onNext, enabled = queue.hasNext) { Icon(Icons.Rounded.SkipNext, "Bài tiếp") }
            IconButton(onClick = onClose) { Icon(Icons.Rounded.Close, "Thoát danh sách phát") }
        }
    }
}

/** Shown when a piece reopens at its saved place: Play continues there, or start over. */
@Composable
private fun ResumeBanner(atUs: Long, onRestart: () -> Unit, onDismiss: () -> Unit, modifier: Modifier = Modifier) {
    Surface(modifier, shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.secondaryContainer, shadowElevation = 4.dp) {
        Row(Modifier.padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Tiếp tục từ ${formatClock(atUs)}", style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSecondaryContainer)
            TextButton(onClick = onRestart) { Text("Phát từ đầu") }
            IconButton(onClick = onDismiss) { Icon(Icons.Rounded.Close, "Ẩn") }
        }
    }
}

@Composable
private fun CenterMessage(text: String, busy: Boolean) {
    Column(Modifier.fillMaxSize().padding(32.dp), verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally) {
        if (busy) { CircularProgressIndicator(); Spacer(Modifier.height(16.dp)) }
        Text(text, textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyLarge)
    }
}

@Composable
private fun ScoreSheet(vm: PianoViewModel, host: ScoreWebHost, loaded: LoadedPiece) {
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
                Text("Không hiển thị được bản nhạc: ${host.error}\nVẫn phát được và xem ở tab Piano roll.",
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

@Composable
private fun Controls(
    vm: PianoViewModel,
    player: PlayerState,
    loaded: LoadedPiece,
    connection: ConnectionState,
    onConnect: () -> Unit,
    onCancelScan: () -> Unit,
    compact: Boolean,
    wide: Boolean,
    onSettings: () -> Unit,
) {
    val live by vm.live.collectAsStateWithLifecycle()
    Surface(tonalElevation = 2.dp) {
        Column(Modifier.navigationBarsPadding().padding(horizontal = 12.dp, vertical = if (compact) 2.dp else 4.dp)) {
            if (!compact) NoticeLine(player, connection, onConnect, onCancelScan, Modifier.fillMaxWidth())
            PositionRow(vm, loaded, live.positionUs, live.measure)
            when {
                compact -> Row(verticalAlignment = Alignment.CenterVertically) {
                    TransportButtons(vm, player, live.positionUs, playSize = 48.dp)
                    Spacer(Modifier.width(12.dp))
                    HandsAndSpeed(vm, player, loaded, onSettings)
                    Spacer(Modifier.width(12.dp))
                    NoticeLine(player, connection, onConnect, onCancelScan, Modifier.weight(1f))
                }
                // Tablet: hands on the left, transport in the middle, speed on the right, one row.
                wide -> Row(Modifier.fillMaxWidth().padding(bottom = 4.dp), horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically) {
                    HandChips(vm, player, loaded)
                    TransportButtons(vm, player, live.positionUs, playSize = 56.dp)
                    SpeedChip(player, onSettings, short = true)
                }
                else -> {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                        TransportButtons(vm, player, live.positionUs, playSize = 56.dp, spread = true)
                    }
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        HandsAndSpeed(vm, player, loaded, onSettings, spread = true)
                    }
                }
            }
        }
    }
}

/** Statuses the play button and the seek bar already show; no line is spent on them. */
private val ROUTINE_STATUS = setOf("", "Đang phát trên FP-30", PlaybackController.STATE_PAUSED, "Đã dừng", "Đã phát xong",
    "Sẵn sàng · âm thanh phát trên đàn")

/** Only what needs attention: a connection problem (with Kết nối / Hủy quét), a playback error, the loop state. */
@Composable
private fun NoticeLine(
    player: PlayerState,
    connection: ConnectionState,
    onConnect: () -> Unit,
    onCancelScan: () -> Unit,
    modifier: Modifier,
) {
    val problem = when {
        !connection.ready -> connection.text
        player.status !in ROUTINE_STATUS -> player.status
        else -> null
    }
    val loopTag = player.loop?.label ?: if (player.loopStartUs != null) "Đã đặt A · chạm lặp lần nữa để đặt B" else null
    if (problem == null && loopTag == null) { Spacer(modifier); return }
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        Text(problem.orEmpty(), Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis,
            style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.error)
        loopTag?.let { Tag(it, strong = true) }
        when {
            connection.ready -> Unit
            connection.scanning -> TextButton(onClick = onCancelScan) { Text("Hủy quét") }
            else -> TextButton(onClick = onConnect, enabled = !connection.connecting) {
                Text(if (connection.connecting) "Đang nối" else "Kết nối")
            }
        }
    }
}

/** Seek bar with the clock and the measure beside it, so nothing sits on top of the buttons. */
@Composable
private fun PositionRow(vm: PianoViewModel, loaded: LoadedPiece, positionUs: Long, measureIndex: Int) {
    var dragging by remember { mutableStateOf(false) }
    var dragValue by remember { mutableFloatStateOf(0f) }
    val duration = loaded.durationUs.coerceAtLeast(1)
    val position = if (dragging) (dragValue * duration).toLong() else positionUs
    val measure = loaded.timeline.measureNumber.getOrNull(measureIndex)?.takeIf { it > 0 }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(formatClock(position) + (measure?.let { " · ô $it" } ?: ""), style = MaterialTheme.typography.labelMedium,
            maxLines = 1, modifier = Modifier.widthIn(min = 84.dp))
        Slider(
            value = if (dragging) dragValue else (positionUs.toFloat() / duration).coerceIn(0f, 1f),
            onValueChange = { dragging = true; dragValue = it },
            onValueChangeFinished = { vm.seekTo((dragValue * duration).toLong()); dragging = false },
            modifier = Modifier.weight(1f).padding(horizontal = 8.dp).height(32.dp).semantics { contentDescription = "Vị trí trong bài" },
        )
        Text(formatClock(loaded.durationUs), style = MaterialTheme.typography.labelMedium)
    }
}

@Composable
private fun TransportButtons(vm: PianoViewModel, player: PlayerState, positionUs: Long, playSize: androidx.compose.ui.unit.Dp, spread: Boolean = false) {
    val gap = if (spread) 28.dp else 4.dp
    Row(horizontalArrangement = Arrangement.spacedBy(gap), verticalAlignment = Alignment.CenterVertically) {
        val looping = player.loop != null || player.loopStartUs != null
        IconButton(onClick = vm::cycleLoop) {
            Icon(if (looping) Icons.Rounded.RepeatOn else Icons.Rounded.Repeat,
                when { player.loop != null -> "Bỏ lặp"; player.loopStartUs != null -> "Đặt điểm cuối đoạn lặp"; else -> "Đặt điểm đầu đoạn lặp" },
                tint = if (looping) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
        }
        IconButton(onClick = { vm.skip(-5_000_000) }) { Icon(Icons.Rounded.Replay5, "Lùi 5 giây") }
        FilledIconButton(onClick = vm::playPause, modifier = Modifier.size(playSize),
            colors = IconButtonDefaults.filledIconButtonColors()) {
            val icon = playSize * 0.53f
            if (player.mode == TransportMode.PLAYING) Icon(Icons.Rounded.Pause, "Tạm dừng", Modifier.size(icon))
            else Icon(Icons.Rounded.PlayArrow, "Phát", Modifier.size(icon))
        }
        IconButton(onClick = vm::stop, enabled = player.mode != TransportMode.IDLE || positionUs > 0 || player.waitingNext) {
            Icon(Icons.Rounded.Stop, "Dừng")
        }
        IconButton(onClick = { vm.skip(5_000_000) }) { Icon(Icons.Rounded.Forward5, "Tới 5 giây") }
    }
}

/** Hand switches and the speed, which opens the playback settings. */
@Composable
private fun HandsAndSpeed(vm: PianoViewModel, player: PlayerState, loaded: LoadedPiece, onSettings: () -> Unit, spread: Boolean = false) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically,
        modifier = if (spread) Modifier.fillMaxWidth() else Modifier) {
        HandChips(vm, player, loaded)
        if (spread) Spacer(Modifier.weight(1f))
        SpeedChip(player, onSettings)
    }
}

@Composable
private fun HandChips(vm: PianoViewModel, player: PlayerState, loaded: LoadedPiece, modifier: Modifier = Modifier) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        if (loaded.canSplitHands) {
            val practised = player.practice?.hands ?: 0
            HandChip("Tay phải", HAND_RIGHT, player.mutedHands, practised, LocalHandColors.current.right, vm)
            HandChip("Tay trái", HAND_LEFT, player.mutedHands, practised, LocalHandColors.current.left, vm)
        } else {
            Text("Không tách được tay", style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun SpeedChip(player: PlayerState, onSettings: () -> Unit, modifier: Modifier = Modifier, short: Boolean = false) {
    AssistChip(
        onClick = onSettings,
        modifier = modifier.semantics { contentDescription = "Tốc độ ${player.speedPermille / 10}%, mở cài đặt phát" },
        label = { Text((if (short) "" else "Tốc độ ") + "${player.speedPermille / 10}%" + if (player.velocityPercent != 100) " · lực ${player.velocityPercent}%" else "") },
        leadingIcon = { Icon(Icons.Rounded.Tune, null, Modifier.size(16.dp)) },
    )
}

@Composable
private fun HandChip(label: String, hand: Int, muted: Int, practised: Int, color: Color, vm: PianoViewModel) {
    val yours = (practised and (1 shl hand)) != 0
    val on = !yours && (muted and (1 shl hand)) == 0
    FilterChip(
        selected = on,
        enabled = !yours,
        onClick = { vm.toggleHand(hand) },
        label = { Text(when { yours -> "$label · bạn đàn"; on -> label; else -> "$label (tắt)" }) },
        leadingIcon = { Box(Modifier.size(10.dp).padding(0.dp)) { Surface(Modifier.fillMaxSize(), shape = RoundedCornerShape(5.dp), color = if (on) color else color.copy(alpha = 0.3f)) {} } },
        colors = FilterChipDefaults.filterChipColors(),
    )
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun SettingsSheet(vm: PianoViewModel, host: ScoreWebHost, player: PlayerState, onMetronome: () -> Unit, onDismiss: () -> Unit) {
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val loaded = player.loaded
    var tint by remember { mutableStateOf(vm.prefs.handTint) }
    var follow by remember { mutableStateOf(vm.prefs.followScore) }
    var scale by remember { mutableIntStateOf(vm.prefs.sheetScale) }
    var speed by remember(player.speedPermille) { mutableFloatStateOf(player.speedPermille / 1000f) }
    var velocity by remember(player.velocityPercent) { mutableFloatStateOf(player.velocityPercent.toFloat()) }
    val pianoVolume by vm.pianoVolume.collectAsStateWithLifecycle()
    val connection by vm.connection.collectAsStateWithLifecycle()
    var volumeReadStalled by remember { mutableStateOf(false) }
    var volumeRefreshAttempt by remember { mutableIntStateOf(0) }
    LaunchedEffect(pianoVolume.value) {
        if (pianoVolume.value != null) volumeReadStalled = false
    }
    LaunchedEffect(connection.ready, connection.bonded, connection.pairing, volumeRefreshAttempt) {
        if (!connection.ready || connection.pairing) {
            volumeReadStalled = false
            return@LaunchedEffect
        }
        volumeReadStalled = false
        val manualRetry = volumeRefreshAttempt > 0
        if (!connection.bonded && !manualRetry) {
            // Unbonded BLE-MIDI link: probe read-only RQ1 once without writing CONNECTION=1, then explain clearly.
            vm.refreshPianoVolume(announceConnection = false, forceAnnounce = false)
            if (vm.pianoVolume.value.value == null) {
                delay(700)
                if (vm.pianoVolume.value.value == null) volumeReadStalled = true
            }
            return@LaunchedEffect
        }
        vm.refreshPianoVolume(announceConnection = manualRetry, forceAnnounce = manualRetry)
        if (vm.pianoVolume.value.value == null) {
            delay(700)
            if (vm.pianoVolume.value.value == null) {
                vm.refreshPianoVolume(announceConnection = true, forceAnnounce = false)
                delay(1000)
                if (vm.pianoVolume.value.value == null) {
                    vm.refreshPianoVolume(announceConnection = true, forceAnnounce = false)
                    delay(1000)
                    if (vm.pianoVolume.value.value == null) volumeReadStalled = true
                }
            }
        }
    }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = state) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 24.dp)) {
            Text("Cài đặt phát", style = MaterialTheme.typography.titleLarge)
            Text("Tốc độ và lực nhấn chỉ áp dụng trong ứng dụng. Riêng âm lượng đàn được gửi tới FP-30 khi bạn kéo thanh trượt; app không đổi âm sắc hay cài đặt khác.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

            PianoVolumeRow(
                volume = pianoVolume,
                ready = connection.ready,
                bonded = connection.bonded,
                pairing = connection.pairing,
                pairingNotice = connection.pairingNotice,
                readStalled = volumeReadStalled,
                onPair = vm::pairConnectedPiano,
                onCancelPair = vm::cancelPianoPairing,
                onRetryRead = { volumeReadStalled = false; volumeRefreshAttempt++ },
                onChange = vm::setPianoVolume,
            )

            Label("Tốc độ: ${(speed * 100).roundToInt()}%")
            Slider(
                value = speed,
                onValueChange = { speed = (it * 20).roundToInt() / 20f },
                onValueChangeFinished = { vm.setSpeed((speed * 1000).roundToInt()) },
                valueRange = PlaybackController.MIN_SPEED_PERMILLE / 1000f..PlaybackController.MAX_SPEED_PERMILLE / 1000f,
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(500, 750, 1000, 1250).forEach { p ->
                    FilterChip(selected = player.speedPermille == p, onClick = { vm.setSpeed(p) }, label = { Text("${p / 10}%") })
                }
            }

            Label("Lực nhấn: ${velocity.roundToInt()}%")
            Slider(
                value = velocity,
                onValueChange = { velocity = ((it / 5).roundToInt() * 5).toFloat() },
                onValueChangeFinished = { vm.setVelocity(velocity.roundToInt()) },
                valueRange = 50f..150f,
            )

            HorizontalDivider(Modifier.padding(vertical = 8.dp))
            if (vm.canClick) {
                SwitchRow("Gõ nhịp trên máy này", "Tiếng tích ở mỗi phách khi bài chạy, phát ở loa của máy này", player.click) { vm.setClick(it) }
            }
            OutlinedButton(onClick = onMetronome, modifier = Modifier.padding(vertical = 4.dp)) {
                Icon(MetronomeIcon, null, Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Máy đếm nhịp")
            }
            if (loaded?.piece?.hasSheet == true) {
                if (loaded.availableVariants.size > 1) {
                    SwitchRow("Chơi các đoạn nhắc lại", "Theo dấu nhắc lại trong bản nhạc (${formatDuration(loaded.piece.durationMs)} so với ${formatDuration(loaded.piece.durationNoRepeatMs)})",
                        player.repeats) { vm.setRepeats(it) }
                }
            } else if (loaded?.usesPedal == true) {
                SwitchRow("Gửi pedal trong file MIDI", "Pedal vang, mềm, sostenuto (CC 64, 67, 66)", player.pedal) { vm.setPedal(it) }
            }

            if (loaded?.piece?.hasSheet == true) {
                Label("Bản nhạc")
                SwitchRow("Tô màu tay trái / tay phải", null, tint) { tint = it; vm.prefs.handTint = it; host.setTint(it) }
                SwitchRow("Tự cuộn theo nốt đang phát", "Vuốt bản nhạc sẽ tạm dừng tự cuộn 4 giây", follow) {
                    follow = it; vm.prefs.followScore = it; host.setFollow(it)
                }
                Label("Cỡ chữ nhạc: $scale")
                Slider(
                    value = scale.toFloat(),
                    onValueChange = { scale = it.roundToInt() },
                    onValueChangeFinished = { vm.prefs.sheetScale = scale; host.setScale(scale) },
                    valueRange = 20f..70f,
                )
            }
            Spacer(Modifier.height(8.dp))
            Button(onClick = onDismiss, modifier = Modifier.align(Alignment.End)) { Text("Xong") }
        }
    }
}

@Composable
fun PianoVolumeRow(
    volume: PianoVolume,
    ready: Boolean,
    bonded: Boolean = true,
    pairing: Boolean = false,
    pairingNotice: String? = null,
    readStalled: Boolean = false,
    onPair: () -> Unit = {},
    onCancelPair: () -> Unit = {},
    onRetryRead: () -> Unit = {},
    onChange: (Int) -> Unit,
) {
    val current = volume.value
    Label(if (current == null) "Âm lượng đàn" else "Âm lượng đàn: $current")
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.AutoMirrored.Rounded.VolumeDown, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Slider(
            value = (current ?: 0).toFloat(),
            onValueChange = {
                val next = it.roundToInt()
                if (next != current) onChange(next)
            },
            valueRange = 0f..RolandParam.VOLUME_MAX.toFloat(),
            enabled = ready && current != null,
            modifier = Modifier.weight(1f).padding(horizontal = 8.dp).semantics { contentDescription = "Âm lượng đàn" },
        )
        Icon(Icons.AutoMirrored.Rounded.VolumeUp, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    val note = when {
        !ready -> "Nối FP-30 để chỉnh âm lượng."
        pairing -> pairingNotice ?: "Đang mở hộp thoại ghép đôi Bluetooth của Android cho FP-30…"
        current == null && !bonded && pairingNotice != null -> pairingNotice
        current == null && readStalled && !bonded ->
            "FP-30 đang nối chưa ghép đôi: phát nhạc vẫn chạy, nhưng đàn cần ghép đôi BLE-MIDI (qua hộp thoại Android) để gửi lại mức âm lượng."
        current == null && readStalled -> "FP-30 chưa phản hồi mức âm lượng hiện tại."
        current == null -> "Đang đọc âm lượng hiện tại từ đàn…"
        volume.limit != null && volume.limit < 4 -> "Đàn đang giới hạn âm lượng ở ${(volume.limit + 1) * 20}% (cài trên đàn)."
        else -> "Giống thanh Master Volume trong app Roland; đổi ngay trên đàn."
    }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        if (pairing) {
            CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp)
            Spacer(Modifier.width(8.dp))
        }
        Text(note, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (ready && current == null && !pairing && readStalled) {
            TextButton(onClick = onRetryRead) { Text("Đọc lại") }
        }
    }
    if (ready && current == null && !bonded) {
        Row(Modifier.fillMaxWidth().padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (pairing) {
                OutlinedButton(onClick = onCancelPair) { Text("Hủy chờ") }
            } else {
                FilledTonalButton(onClick = onPair) { Text("Ghép đôi BLE-MIDI") }
            }
        }
    }
}

@Composable
private fun Label(text: String) {
    Text(text, style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 16.dp))
}

@Composable
private fun SwitchRow(title: String, detail: String?, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            if (detail != null) Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun InfoSheet(loaded: LoadedPiece, history: List<PracticeResult>, onDelete: (() -> Unit)?, onDismiss: () -> Unit) {
    val piece = loaded.piece
    val uri = LocalUriHandler.current
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 24.dp)) {
            Text(piece.title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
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
        Text(label, Modifier.width(136.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
    }
}

/** "1756/01/27/-1791/12/05/" -> "1756 - 1791". */
fun lifeYears(dates: String?): String? {
    if (dates == null) return null
    val years = Regex("(?<![0-9])([0-9]{4})").findAll(dates).map { it.value }.toList()
    return when (years.size) { 0 -> null; 1 -> years[0]; else -> "${years.first()} - ${years.last()}" }
}

