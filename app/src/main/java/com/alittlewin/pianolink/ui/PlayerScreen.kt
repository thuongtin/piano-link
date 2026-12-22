package com.alittlewin.pianolink.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.School
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.alittlewin.pianolink.app.ConnectionState
import com.alittlewin.pianolink.app.PianoViewModel
import com.alittlewin.pianolink.app.PlayQueue
import com.alittlewin.pianolink.app.PlayerState
import com.alittlewin.pianolink.app.TransportMode
import com.alittlewin.pianolink.learn.Curriculum
import com.alittlewin.pianolink.learn.LessonSteps
import com.alittlewin.pianolink.library.UserLibrary

internal enum class ScoreView(val label: String) { SHEET("Bản nhạc"), ROLL("Piano roll") }

/** The open piece or lesson, full screen: score, keyboard and controls. */
@Composable
fun PlayerScreen(vm: PianoViewModel, host: ScoreWebHost, onConnect: () -> Unit, onPiano: () -> Unit, onBack: () -> Unit) {
    val stars by vm.stars.collectAsStateWithLifecycle()
    val stepsDone by vm.steps.collectAsStateWithLifecycle()
    val award by vm.lessonAward.collectAsStateWithLifecycle()
    val countIn by vm.countIn.collectAsStateWithLifecycle()
    val countInEnabled by vm.countInEnabled.collectAsStateWithLifecycle()
    val player by vm.player.collectAsStateWithLifecycle()
    val connection by vm.connection.collectAsStateWithLifecycle()
    val favorites by vm.favorites.collectAsStateWithLifecycle()
    val pinned by vm.pinnedLessons.collectAsStateWithLifecycle()
    val practice by vm.practice.collectAsStateWithLifecycle()
    val summary by vm.practiceSummary.collectAsStateWithLifecycle()
    val history by vm.practiceHistory.collectAsStateWithLifecycle()
    val queue by vm.queue.collectAsStateWithLifecycle()
    val pieces by vm.pieces.collectAsStateWithLifecycle()
    var view by rememberSaveable { mutableStateOf(ScoreView.SHEET) }
    var showLesson by rememberSaveable { mutableStateOf(false) }
    var showMetronome by rememberSaveable { mutableStateOf(false) }
    var showSettings by rememberSaveable { mutableStateOf(false) }
    var showInfo by rememberSaveable { mutableStateOf(false) }
    var showPractice by rememberSaveable { mutableStateOf(false) }
    var showSwitch by rememberSaveable { mutableStateOf(false) }
    // The lesson card opens by itself once per lesson, when its score is ready.
    var introducedLesson by rememberSaveable { mutableStateOf<String?>(null) }
    val loaded = player.loaded
    val lesson = player.lesson
    val hasSheet = loaded?.piece?.hasSheet == true
    // Note reading needs the staff: the piano roll would show where each key is.
    val readingRun = practice != null && lesson?.lesson?.reading == true
    val shown = if (!hasSheet) ScoreView.ROLL else if (readingRun) ScoreView.SHEET else view
    val exercise = lesson != null && !lesson.lesson.isLibraryPiece
    val layout = remember(loaded, exercise) { KeyLayout.forTimeline(loaded?.timeline, if (exercise) 24 else 36) }
    LaunchedEffect(lesson?.lesson?.id, loaded?.piece?.id) {
        val id = lesson?.lesson?.id
        if (id != null && loaded != null && introducedLesson != id) { introducedLesson = id; showLesson = true }
    }
    val size = windowSize()
    val openPractice = { if (lesson != null) showLesson = true else showPractice = true }

    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))) {
            PlayerHeader(
                player = player, connection = connection, size = size,
                favorite = loaded?.piece?.let { if (lesson != null) lesson.lesson.id in pinned else it.id in favorites } == true,
                view = shown.takeIf { hasSheet }, onView = { view = it },
                onBack = onBack,
                onFavorite = { if (lesson != null) vm.togglePinLesson(lesson.lesson.id) else loaded?.let { vm.toggleFavorite(it.piece.id) } },
                onSwitch = { showSwitch = true }, onPractice = openPractice, onMetronome = { showMetronome = true },
                onInfo = { showInfo = true }, onPiano = onPiano, onSettings = { showSettings = true },
            )
            if (hasSheet && !size.wideHeader) ViewSwitch(shown, { view = it }, Modifier.fillMaxWidth().padding(horizontal = 12.dp))
            Box(Modifier.weight(1f).fillMaxWidth()) {
                when {
                    loaded == null -> Opening(player.error, onBack)
                    shown == ScoreView.SHEET -> ScoreSheet(vm, host, loaded)
                    else -> PianoRoll(vm.live, loaded.timeline, layout, MaterialTheme.colorScheme.surfaceContainerLowest)
                }
                if (loaded != null && player.loadingId != null) CircularProgressIndicator(Modifier.align(Alignment.Center))
                countIn?.let { CountInOverlay(it, Modifier.align(Alignment.Center)) }
                val resumeAt = player.resumedFromUs
                if (loaded != null && resumeAt != null && player.mode == TransportMode.IDLE) {
                    ResumeBanner(resumeAt, onRestart = vm::restartFromTop, onDismiss = vm::dismissResume,
                        modifier = Modifier.align(Alignment.BottomCenter).padding(12.dp))
                }
            }
            if (loaded != null) {
                practice?.let {
                    val stepLabel = lesson?.let { ref ->
                        val all = LessonSteps.of(ref.lesson)
                        val at = all.indexOfFirst { s -> s.config?.mode == it.config.mode && s.config.hands == it.config.hands }
                        if (at < 0) null else "Bước ${at + 1}/${all.size} · ${all[at].title}"
                    }
                    PracticeBar(it, onOptions = openPractice, onClose = vm::stopPractice,
                        hintsOnSheet = (shown == ScoreView.SHEET && host.error == null) || readingRun, stepLabel = stepLabel)
                }
                queue?.let { q ->
                    val next = if (q.hasNext) pieces.firstOrNull { it.id == q.ids[q.index + 1] }?.title else null
                    QueueBar(q, next, onNext = vm::skipNext, onClose = vm::clearQueue)
                }
                PlayerNotice(player, connection)
                // Lessons: taller keys, so the finger numbers on them are easy to read.
                val keys = when {
                    exercise -> if (size.short) 64.dp else 104.dp
                    size.short -> if (shown == ScoreView.ROLL) 56.dp else 40.dp
                    shown == ScoreView.ROLL -> 80.dp
                    else -> 60.dp
                }
                // Note reading: while the user plays, the keys give nothing away; the staff is the only guide.
                Keyboard(vm.live, layout, Modifier.fillMaxWidth().height(keys), input = vm.input,
                    targets = if (readingRun) emptyList() else practice?.expected.orEmpty(),
                    timeline = if (exercise && !readingRun) loaded.timeline else null,
                    fingerOf = if (exercise && !readingRun) lesson.lesson::finger else null, lit = !readingRun)
                PlayerControls(vm, player, loaded, connection, size, onPiano) { showSettings = true }
            }
        }
    }

    if (showSwitch) QuickSwitchSheet(vm) { showSwitch = false }
    if (showSettings) PlaybackSettingsSheet(vm, host, player, onMetronome = { showSettings = false; showMetronome = true }) { showSettings = false }
    if (showMetronome) MetronomeSheet(vm, onConnect) { showMetronome = false }
    if (showLesson && lesson != null && loaded != null) {
        LessonSheet(
            ref = lesson, player = player, stars = stars[lesson.lesson.id] ?: 0, done = stepsDone[lesson.lesson.id].orEmpty(),
            favorite = lesson.lesson.id in pinned, connection = connection,
            canClick = vm.canClick, countIn = countInEnabled,
            onToggleFavorite = { vm.togglePinLesson(lesson.lesson.id) }, onPiano = { showLesson = false; onPiano() },
            onSpeed = vm::setSpeed, onClick = vm::setClick, onCountIn = vm::setCountIn, onRun = vm::startRun,
            onMore = { showPractice = true }, onNext = vm::openLesson,
        ) { showLesson = false }
    }
    if (showPractice && loaded != null) {
        PracticeSheet(player, loaded, connection, onPiano = { showPractice = false; onPiano() }, onSpeed = vm::setSpeed,
            onStart = vm::beginPractice, onStop = vm::stopPractice) { showPractice = false }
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

/** One row: Back, what is open, and every action. Narrow screens fold the rare ones into a menu. */
@Composable
private fun PlayerHeader(
    player: PlayerState,
    connection: ConnectionState,
    size: WindowSize,
    favorite: Boolean,
    /** Null when the piece has no score to switch to. */
    view: ScoreView?,
    onView: (ScoreView) -> Unit,
    onBack: () -> Unit,
    onFavorite: () -> Unit,
    onSwitch: () -> Unit,
    onPractice: () -> Unit,
    onMetronome: () -> Unit,
    onInfo: () -> Unit,
    onPiano: () -> Unit,
    onSettings: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val piece = player.loaded?.piece
    val lesson = player.lesson
    val practising = player.practice != null
    var menu by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth().statusBarsPadding().heightIn(min = if (size.short) 52.dp else 60.dp).padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Quay lại") }
        Column(Modifier.weight(1f).padding(end = 4.dp)) {
            Text(piece?.title ?: if (player.error != null) "Không mở được" else "Đang mở…", maxLines = 1, overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.titleLarge, modifier = Modifier.semantics { heading() })
            piece?.let {
                val detail = if (lesson != null) "${lesson.stage.title} · bài ${lesson.number}"
                else listOf(it.composerLine, it.subtitle()).filter(String::isNotEmpty).joinToString(" · ")
                Text(detail, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
            }
        }
        // A lesson exercise belongs to the course, so its heart pins the lesson.
        if (piece != null) FavoriteButton(favorite, null, onFavorite)
        IconButton(onClick = onSwitch) { Icon(Icons.AutoMirrored.Rounded.QueueMusic, "Đổi bài nhanh") }
        if (piece != null && size.wideHeader) {
            if (view != null) ViewSwitch(view, onView, Modifier.padding(horizontal = 4.dp).width(IntrinsicSize.Max))
            if (size.twoPane) IconButton(onClick = onMetronome) { Icon(MetronomeIcon, "Máy đếm nhịp") }
        }
        if (piece != null) IconButton(onClick = onPractice) {
            Icon(Icons.Rounded.School, if (lesson != null) "Các bước của bài học" else if (practising) "Tùy chọn luyện tập" else "Luyện tập",
                tint = if (practising) colors.primary else LocalContentColor.current)
        }
        PianoButton(connection, onPiano, compact = !size.twoPane)
        if (size.twoPane && piece != null) IconButton(onClick = onInfo) { Icon(Icons.Rounded.Info, "Thông tin bản nhạc") }
        if (size.twoPane) IconButton(onClick = onSettings) { Icon(Icons.Rounded.Tune, "Cài đặt phát") }
        else Box {
            IconButton(onClick = { menu = true }) { Icon(Icons.Rounded.MoreVert, "Thêm") }
            DropdownMenu(menu, { menu = false }) {
                val entry = @Composable { text: String, icon: ImageVector, action: () -> Unit ->
                    DropdownMenuItem({ Text(text, style = MaterialTheme.typography.bodyLarge) }, { menu = false; action() },
                        leadingIcon = { Icon(icon, null) }, modifier = Modifier.heightIn(min = 52.dp))
                }
                entry("Cài đặt phát", Icons.Rounded.Tune, onSettings)
                if (piece != null) {
                    entry("Thông tin bản nhạc", Icons.Rounded.Info, onInfo)
                    entry("Máy đếm nhịp", MetronomeIcon, onMetronome)
                }
            }
        }
    }
}

@Composable
private fun ViewSwitch(view: ScoreView, onView: (ScoreView) -> Unit, modifier: Modifier = Modifier) {
    SingleChoiceSegmentedButtonRow(modifier) {
        ScoreView.entries.forEachIndexed { i, v ->
            SegmentedButton(selected = view == v, onClick = { onView(v) }, shape = SegmentedButtonDefaults.itemShape(i, ScoreView.entries.size),
                icon = {}, label = { Text(v.label, maxLines = 1, softWrap = false) })
        }
    }
}

@Composable
private fun Opening(error: String?, onBack: () -> Unit) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        if (error != null) EmptyState(Icons.Rounded.ErrorOutline, "Không mở được bản nhạc", error) {
            FilledTonalButton(onClick = onBack) { Text("Quay lại") }
        } else Column(horizontalAlignment = Alignment.CenterHorizontally) {
            CircularProgressIndicator()
            Text("Đang mở bản nhạc…", Modifier.padding(top = 16.dp), style = MaterialTheme.typography.bodyLarge)
        }
    }
}

/** The list being played (Phát tất cả / Ngẫu nhiên): where we are, what comes next, skip and leave it. */
@Composable
private fun QueueBar(queue: PlayQueue, nextTitle: String?, onNext: () -> Unit, onClose: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Surface(color = colors.surfaceContainerHigh) {
        Row(Modifier.fillMaxWidth().height(48.dp).padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(if (queue.shuffled) Icons.Rounded.Shuffle else Icons.AutoMirrored.Rounded.QueueMusic,
                if (queue.shuffled) "Ngẫu nhiên" else "Phát tất cả", Modifier.size(20.dp), tint = colors.primary)
            Text(queue.label + if (nextTitle != null) " · Tiếp: $nextTitle" else " · Bài cuối",
                style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f).padding(horizontal = 10.dp))
            if (queue.hasNext) TextButton(onClick = onNext) {
                Icon(Icons.Rounded.SkipNext, null, Modifier.size(20.dp)); Spacer(Modifier.width(6.dp)); Text("Bài tiếp")
            }
            IconButton(onClick = onClose) { Icon(Icons.Rounded.Close, "Thoát danh sách phát") }
        }
    }
}

/** Shown when a piece reopens at its saved place: Play continues there, or start over. */
@Composable
private fun ResumeBanner(atUs: Long, onRestart: () -> Unit, onDismiss: () -> Unit, modifier: Modifier = Modifier) {
    Surface(modifier, shape = CircleShape, color = MaterialTheme.colorScheme.inverseSurface,
        contentColor = MaterialTheme.colorScheme.inverseOnSurface, shadowElevation = 4.dp) {
        Row(Modifier.padding(start = 20.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Tiếp tục từ ${formatClock(atUs)}", style = MaterialTheme.typography.bodyMedium)
            TextButton(onClick = onRestart, colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.inversePrimary)) {
                Text("Phát từ đầu")
            }
            IconButton(onClick = onDismiss) { Icon(Icons.Rounded.Close, "Ẩn") }
        }
    }
}
