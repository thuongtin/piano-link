package com.alittlewin.pianolink.app

import android.Manifest
import android.app.Application
import android.content.Intent
import android.content.pm.PackageManager
import android.util.Log
import android.net.Uri
import android.os.SystemClock
import android.provider.OpenableColumns
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.alittlewin.pianolink.BluetoothMidiTransport
import com.alittlewin.pianolink.MasterVolumeSync
import com.alittlewin.pianolink.PlaybackController
import com.alittlewin.pianolink.RolandParam
import com.alittlewin.pianolink.input.LiveInput
import com.alittlewin.pianolink.learn.BeatGrid
import com.alittlewin.pianolink.learn.ClickPlayer
import com.alittlewin.pianolink.learn.Curriculum
import com.alittlewin.pianolink.learn.LearnFilter
import com.alittlewin.pianolink.learn.LearnProgress
import com.alittlewin.pianolink.learn.Learner
import com.alittlewin.pianolink.learn.LearnerProfiles
import com.alittlewin.pianolink.learn.Lesson
import com.alittlewin.pianolink.learn.LessonEntry
import com.alittlewin.pianolink.learn.LessonRef
import com.alittlewin.pianolink.learn.LessonStep
import com.alittlewin.pianolink.learn.LessonSteps
import com.alittlewin.pianolink.learn.RhythmPractice
import com.alittlewin.pianolink.learn.RhythmGate
import com.alittlewin.pianolink.learn.Metronome
import com.alittlewin.pianolink.learn.Review
import com.alittlewin.pianolink.learn.Stage
import com.alittlewin.pianolink.library.CatalogLoader
import com.alittlewin.pianolink.library.LibraryFilter
import com.alittlewin.pianolink.library.LibraryPrefs
import com.alittlewin.pianolink.library.ThemeMode
import com.alittlewin.pianolink.library.Piece
import com.alittlewin.pianolink.library.UserLibrary
import com.alittlewin.pianolink.midi.MidiFile
import com.alittlewin.pianolink.practice.LatencyEstimate
import com.alittlewin.pianolink.practice.PedalCheck
import com.alittlewin.pianolink.practice.PracticeConfig
import com.alittlewin.pianolink.practice.PracticeHistory
import com.alittlewin.pianolink.practice.PracticeMarks
import com.alittlewin.pianolink.practice.PracticeProgress
import com.alittlewin.pianolink.practice.PracticeResult
import com.alittlewin.pianolink.practice.PracticeScore
import com.alittlewin.pianolink.practice.PracticeSession
import com.alittlewin.pianolink.score.PlnFile
import com.alittlewin.pianolink.ui.subtitle
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

enum class TransportMode { IDLE, PLAYING, PAUSED }

data class ConnectionState(
    val text: String = "Đang kiểm tra kết nối FP-30…",
    val ready: Boolean = false,
    val bonded: Boolean = false,
    val pairing: Boolean = false,
    val pairingNotice: String? = null,
    val connecting: Boolean = false,
    val scanning: Boolean = false,
    val needsPermission: Boolean = false,
)

/** Piano master volume as last reported by the FP-30 (null until it answers). Limit 0..4 caps it in 20% steps. */
data class PianoVolume(val value: Int? = null, val limit: Int? = null)

/**
 * "Phát tất cả" / "Ngẫu nhiên" over a filtered list: the pieces play one after another on the piano.
 * A shuffled queue is one permutation of the list, so no piece repeats.
 */
data class PlayQueue(val title: String, val ids: List<String>, val index: Int, val shuffled: Boolean) {
    val currentId: String get() = ids[index]
    val hasNext: Boolean get() = index + 1 < ids.size
    val label: String get() = "$title · ${index + 1}/${ids.size}"
}

data class LoopRange(val startUs: Long, val endUs: Long, val label: String)

/** The FP-30's own metronome as last reported by the piano (null until it answers). */
data class PianoMetronome(val on: Boolean? = null, val tempo: Int? = null, val volume: Int? = null) {
    val known: Boolean get() = on != null || tempo != null || volume != null
}

/**
 * The Bluetooth delay test: clicks sent so far ([beat] of [beats]) and keys heard; then the
 * [result], or why it could not run ([failed]).
 */
data class LatencyTest(
    val running: Boolean = false, val beat: Int = 0, val beats: Int = 0, val keys: Int = 0,
    val result: LatencyEstimate.Result? = null, val failed: String? = null,
)

/** Count-in before a run: beat [beat] of [of]. */
data class CountIn(val beat: Int, val of: Int)

/**
 * The lesson run that just ended: [earned] stars by this run, [best] kept so far, whether it
 * passed its [step], and the step to do next ([next] null when every step is passed).
 */
data class LessonAward(
    val lessonId: String, val earned: Int, val best: Int,
    val step: LessonStep? = null, val stepPassed: Boolean = false, val next: LessonStep? = null,
)

data class PlayerState(
    val loaded: LoadedPiece? = null,
    val loadingId: String? = null,
    val error: String? = null,
    val mode: TransportMode = TransportMode.IDLE,
    val status: String = "",
    val speedPermille: Int = 1000,
    val velocityPercent: Int = 100,
    /** bit0 right hand muted, bit1 left hand muted. */
    val mutedHands: Int = 0,
    val pedal: Boolean = true,
    val repeats: Boolean = true,
    val loopStartUs: Long? = null,
    val loop: LoopRange? = null,
    /** Set when the piece was reopened at its saved position; cleared on Play or "Phát từ đầu". */
    val resumedFromUs: Long? = null,
    /** Non-null while practising: the hands the user plays are left to them and graded. */
    val practice: PracticeConfig? = null,
    /** Set when the piece was opened from "Học đàn": the lesson it belongs to. */
    val lesson: LessonRef? = null,
    /** Click on this device's speaker on every beat while the app plays (not in wait mode). */
    val click: Boolean = false,
    /** True while waiting through the silent pause before advancing to the next queue piece. */
    val waitingNext: Boolean = false,
)

/** Snapshot for the live views. [wallNanos] lets the piano roll extrapolate between updates. */
class LiveFrame(
    val positionUs: Long,
    val wallNanos: Long,
    val playing: Boolean,
    val speedPermille: Int,
    /** Timeline indices lit at [positionUs]. */
    val active: IntArray,
    /** Per MIDI key: 0 none, 1 right hand, 2 left hand, 3 both or unknown. */
    val keys: ByteArray,
    val measure: Int,
) {
    companion object { val EMPTY = LiveFrame(0, 0, false, 1000, IntArray(0), ByteArray(128), -1) }
}

class PianoViewModel(app: Application) : AndroidViewModel(app) {
    val prefs = LibraryPrefs(app)
    private val userLibrary = UserLibrary(app)
    private var catalog: List<Piece> = emptyList()

    private val _pieces = MutableStateFlow<List<Piece>>(emptyList())
    val pieces: StateFlow<List<Piece>> = _pieces.asStateFlow()
    private val _catalogError = MutableStateFlow<String?>(null)
    val catalogError: StateFlow<String?> = _catalogError.asStateFlow()
    private val _favorites = MutableStateFlow(prefs.favorites())
    val favorites: StateFlow<Set<String>> = _favorites.asStateFlow()
    private val _recent = MutableStateFlow(prefs.recent())
    /** Ids of the last opened library pieces, newest first. */
    val recent: StateFlow<List<String>> = _recent.asStateFlow()
    private val _themeMode = MutableStateFlow(prefs.themeMode)
    val themeMode: StateFlow<ThemeMode> = _themeMode.asStateFlow()
    val filter = MutableStateFlow(LibraryFilter())
    val visible: StateFlow<List<Piece>> = combine(_pieces, filter, _favorites, _recent) { all, f, fav, rec -> f.apply(all, fav, rec) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    private val _connection = MutableStateFlow(ConnectionState())
    val connection: StateFlow<ConnectionState> = _connection.asStateFlow()
    private val _player = MutableStateFlow(PlayerState(repeats = prefs.playRepeats))
    val player: StateFlow<PlayerState> = _player.asStateFlow()
    private val _pianoVolume = MutableStateFlow(PianoVolume())
    val pianoVolume: StateFlow<PianoVolume> = _pianoVolume.asStateFlow()
    private val volumeEditSeq = AtomicLong(0L)
    private val _live = MutableStateFlow(LiveFrame.EMPTY)
    val live: StateFlow<LiveFrame> = _live.asStateFlow()

    /** What the user plays on the FP-30 itself (received only; nothing is sent back). */
    private val inputTracker = LiveInput()
    private val _input = MutableStateFlow(LiveInput.Snapshot.EMPTY)
    val input: StateFlow<LiveInput.Snapshot> = _input.asStateFlow()

    // ---- Learners ----
    private val profiles = LearnerProfiles(app)
    private val _learners = MutableStateFlow(profiles.all())
    val learners: StateFlow<List<Learner>> = _learners.asStateFlow()
    private val _learner = MutableStateFlow(profiles.current())
    /** Who is learning now: stars, steps, reviews and practice results are theirs. */
    val learner: StateFlow<Learner> = _learner.asStateFlow()

    // ---- Practice ----
    /** Replaced on the MIDI thread when the learner changes, after any result still being saved. */
    @Volatile private var history = PracticeHistory(app, profiles.currentId)
    /** Pedal lessons: whether the pedal was changed at each bar of the run. MIDI thread. */
    @Volatile private var pedalCheck: PedalCheck? = null
    /** Bluetooth delay test in progress: the user's keys go to it, not to grading. */
    @Volatile private var probing = false
    private val _latencyTest = MutableStateFlow<LatencyTest?>(null)
    val latencyTest: StateFlow<LatencyTest?> = _latencyTest.asStateFlow()
    private val _latencyMs = MutableStateFlow(profiles.inputLatencyMs)
    /** Saved Bluetooth delay of this device (ms); keys are graded that much earlier. */
    val latencyMs: StateFlow<Int> = _latencyMs.asStateFlow()
    /** Grades the current run; read and written on the MIDI thread, replaced from the main thread. */
    @Volatile private var practiceSession: PracticeSession? = null
    private val _practice = MutableStateFlow<PracticeProgress?>(null)
    val practice: StateFlow<PracticeProgress?> = _practice.asStateFlow()
    /** Result of the run that just ended; the player shows it until dismissed. */
    /** Keys the player struck while practising, for the sheet (wrong notes, held lengths, what comes next). */
    @Volatile private var marks: PracticeMarks? = null
    private val _sheetMarks = MutableStateFlow(PracticeMarks.Snapshot.EMPTY)
    val sheetMarks: StateFlow<PracticeMarks.Snapshot> = _sheetMarks.asStateFlow()
    private val _practiceSummary = MutableStateFlow<PracticeResult?>(null)
    val practiceSummary: StateFlow<PracticeResult?> = _practiceSummary.asStateFlow()
    /** Saved results of the loaded piece, newest first. */
    private val _practiceHistory = MutableStateFlow<List<PracticeResult>>(emptyList())
    val practiceHistory: StateFlow<List<PracticeResult>> = _practiceHistory.asStateFlow()
    /** Piece whose results [practiceHistory] shows; a late save of the previous piece must not replace them. */
    @Volatile private var historyPieceId: String? = null

    // ---- Learn ----
    @Volatile private var learn = LearnProgress(app, profiles.currentId)
    private val _stages = MutableStateFlow<List<Stage>>(emptyList())
    val stages: StateFlow<List<Stage>> = _stages.asStateFlow()
    /** Flattened, pre-indexed course lessons enriched with backing catalog metadata for instant search. */
    val lessonEntries: StateFlow<List<LessonEntry>> = combine(_stages, _pieces) { stages, pieces ->
        LearnFilter.index(stages, pieces.associateBy { it.id })
    }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    private val _learnFilter = MutableStateFlow(LearnFilter())
    val learnFilter: StateFlow<LearnFilter> = _learnFilter.asStateFlow()
    private val _pinnedLessons = MutableStateFlow(learn.pinnedLessons())
    /** Favorite course lesson ids for the current learner (legacy "pinned" key), newest favorited first. */
    val pinnedLessons: StateFlow<List<String>> = _pinnedLessons.asStateFlow()
    private val _recentLessons = MutableStateFlow(learn.recentLessons())
    /** Recently opened lesson ids for the current learner, newest first. */
    val recentLessons: StateFlow<List<String>> = _recentLessons.asStateFlow()
    private val _stars = MutableStateFlow(learn.stars())
    val stars: StateFlow<Map<String, Int>> = _stars.asStateFlow()
    private val _steps = MutableStateFlow(learn.steps())
    /** Passed step keys per lesson id. */
    val steps: StateFlow<Map<String, Set<String>>> = _steps.asStateFlow()
    private val _reviews = MutableStateFlow(learn.reviews())
    /** Learnt lessons and when each is due for review, soonest first. */
    val reviews: StateFlow<List<Review>> = _reviews.asStateFlow()
    private val _lessonAward = MutableStateFlow<LessonAward?>(null)
    val lessonAward: StateFlow<LessonAward?> = _lessonAward.asStateFlow()
    val lastLessonId: String? get() = activeLearnProgress().lastLesson
    private val click = ClickPlayer()
    val rhythmPractice = RhythmPractice(app)
    /** Free metronome on this device's speaker; independent of the piano. */
    val metronome = Metronome(click)
    private val _countIn = MutableStateFlow<CountIn?>(null)
    val countIn: StateFlow<CountIn?> = _countIn.asStateFlow()
    private val _countInEnabled = MutableStateFlow(learn.countIn)
    val countInEnabled: StateFlow<Boolean> = _countInEnabled.asStateFlow()
    private var runJob: Job? = null
    @Volatile private var beatGrid: BeatGrid? = null
    /** Click scheduling state; MIDI thread only. */
    private var nextBeat = 0
    private var clickPositionUs = -1L
    private val _pianoMetronome = MutableStateFlow(PianoMetronome())
    val pianoMetronome: StateFlow<PianoMetronome> = _pianoMetronome.asStateFlow()

    /** Where the next Play starts when nothing is running. */
    @Volatile private var cueUs = 0L
    /** Last position reported while playing or paused; an unexpected stop resumes from here. */
    @Volatile private var lastPositionUs = 0L
    /** Set by an explicit Stop or a new piece: the next idle report rewinds to the top. */
    @Volatile private var rewindOnIdle = false
    private var loadToken = 0L
    /** Piece whose position the transport is reporting; positions are saved under this id. */
    @Volatile private var activeId: String? = null
    /** Set by an explicit Stop: forget the saved position of that piece. */
    @Volatile private var forgetOnIdle = false
    private val _queue = MutableStateFlow<PlayQueue?>(null)
    val queue: StateFlow<PlayQueue?> = _queue.asStateFlow()
    private val gapLock = Any()
    /** True between two queue pieces: the idle gap must not stop the background service. */
    private var holdBackground = false
    /** The silent pause between two queue pieces; cancelled by any manual change. */
    private var gapJob: Job? = null
    /** Monotonic counter so a manual cancellation cannot be raced by an in-flight finish. */
    private var gapToken = 0L
    private var lastSaveNanos = 0L

    private val transport: BluetoothMidiTransport = BluetoothMidiTransport(app, object : BluetoothMidiTransport.Listener {
        override fun onState(state: String, ready: Boolean) {
            val wasReady = _connection.value.ready
            rhythmPractice.setMidiReady(ready)
            val scanningNow = !ready && transport.isScanning()
            val connectingNow = !ready && (transport.isConnecting() || state.startsWith("Đang"))
            _connection.value = ConnectionState(
                text = state,
                ready = ready,
                bonded = ready && transport.isBonded(),
                pairing = ready && transport.isPairing(),
                pairingNotice = if (ready) transport.pairingNotice() else null,
                connecting = connectingNow,
                scanning = scanningNow,
            )
            volumeSync.onConnectionChanged(ready)
            if (ready && !wasReady) controller.connectionReady()
            if (!ready) {
                if (wasReady) {
                    cancelGap(releaseHold = true)
                    // Non-error reconnect transition (e.g. post-bond GATT drop) skips onError(); pause controller cleanly.
                    if (connectingNow) controller.connectionLost()
                }
                _pianoMetronome.value = PianoMetronome(); releaseInput()
            }
        }
        override fun onChannelMessage(status: Int, data1: Int, data2: Int) {
            rhythmPractice.midi(status, data1, data2)
            // Only the user's keys are graded; the piano never receives anything for this.
            if (status and 0xf0 == 0x90 && data2 > 0 && (practiceSession != null || probing)) {
                controller.keyPlayed(data1, SystemClock.elapsedRealtimeNanos())
            }
            if (status and 0xf0 == 0xb0 && data1 == 64 && practiceSession != null && pedalCheck != null) {
                controller.pedalPlayed(data2 >= 64, SystemClock.elapsedRealtimeNanos())
            }
            val up = status and 0xf0 == 0x80 || (status and 0xf0 == 0x90 && data2 == 0)
            if (up && practiceSession != null) {
                // Same thread as the grading of the Note On, so a quick tap is released after it was recorded.
                val at = SystemClock.elapsedRealtimeNanos()
                controller.onMidiThread {
                    if (marks?.release(data1, at, _player.value.speedPermille) == true) publishMarks()
                }
            }
            if (inputTracker.accept(status, data1, data2, SystemClock.elapsedRealtimeNanos())) _input.value = inputTracker.snapshot()
        }
        override fun onParam(address: Int, value: Int) {
            when (address) {
                RolandParam.MASTER_VOLUME, RolandParam.MASTER_VOLUME_LIMIT -> volumeSync.onParam(address, value)
                RolandParam.METRONOME_STATUS -> _pianoMetronome.update { it.copy(on = value == 1) }
                RolandParam.TEMPO -> if (value in 10..500) _pianoMetronome.update { it.copy(tempo = value) }
                RolandParam.METRONOME_VOLUME -> if (value in 0..RolandParam.METRONOME_VOLUME_MAX) _pianoMetronome.update { it.copy(volume = value) }
            }
        }
        override fun onError(message: String) {
            rhythmPractice.setMidiReady(false)
            cancelGap(releaseHold = true)
            _connection.value = ConnectionState(
                text = message,
                ready = false,
                needsPermission = message.contains("quyền", ignoreCase = true),
            )
            volumeSync.onConnectionChanged(false)
            _pianoMetronome.value = PianoMetronome()
            releaseInput()
            controller.connectionLost()
        }
    })

    private val volumeSync: MasterVolumeSync = MasterVolumeSync(transport) { value, limit, appliedSeq ->
        if (appliedSeq < 0L) {
            _pianoVolume.value = PianoVolume()
        } else if (appliedSeq == volumeEditSeq.get()) {
            _pianoVolume.value = PianoVolume(value = value, limit = limit)
        } else {
            _pianoVolume.update { it.copy(limit = limit) }
        }
    }

    private val controller: PlaybackController = PlaybackController(transport, object : PlaybackController.Listener {
        override fun onPlayback(state: String, playing: Boolean, positionMicros: Long, durationMicros: Long) {
            val mode = when {
                playing -> TransportMode.PLAYING
                PlaybackController.isPausedState(state) -> TransportMode.PAUSED
                else -> TransportMode.IDLE
            }
            var position = positionMicros
            val owner = activeId
            if (mode == TransportMode.IDLE) {
                // Stop or the end of the piece rewinds; a lost connection keeps the place.
                val finished = durationMicros > 0 && positionMicros >= durationMicros
                if (owner != null) prefs.setPosition(owner, if (finished || forgetOnIdle) 0 else lastPositionUs)
                val q = _queue.value
                if (finished && !forgetOnIdle && !rewindOnIdle && owner != null && q?.currentId == owner && practiceSession == null) {
                    when {
                        !q.hasNext -> {
                            _queue.value = null
                            cancelGap(releaseHold = true)
                        }
                        // A pause between pieces so the listener can tell where one ends and the next begins.
                        transport.isReady() -> scheduleQueueGap(owner)
                        else -> cancelGap(releaseHold = true)
                    }
                }
                forgetOnIdle = false
                activeId = null
                cueUs = if (rewindOnIdle || finished) 0 else lastPositionUs
                rewindOnIdle = false
                lastPositionUs = cueUs
                position = cueUs
            } else {
                lastPositionUs = positionMicros
                val now = SystemClock.elapsedRealtimeNanos()
                // Survive process death while playing: save every few seconds, and on every pause.
                if (owner != null && (mode == TransportMode.PAUSED || now - lastSaveNanos > SAVE_EVERY_NANOS)) {
                    lastSaveNanos = now
                    prefs.setPosition(owner, positionMicros)
                }
            }
            val previous = _player.value.mode
            if (mode == TransportMode.IDLE && previous != TransportMode.IDLE) {
                endPracticeRun(complete = durationMicros > 0 && positionMicros >= durationMicros, summary = true)
            }
            _player.update { it.copy(mode = mode, status = state) }
            publish(position, mode == TransportMode.PLAYING)
            if (mode == TransportMode.PLAYING) {
                rhythmPractice.stop()
                scheduleClicks(position)
            }
            else if (previous == TransportMode.PLAYING) { clickPositionUs = -1; click.cancel() }
            if (mode == TransportMode.PLAYING) synchronized(gapLock) { holdBackground = false }
            val serviceRunning = syncBackground(position)
            if (mode == TransportMode.PLAYING && previous != TransportMode.PLAYING && !serviceRunning) startBackgroundService()
        }

        override fun onPractice(session: PracticeSession, waiting: Boolean, positionMicros: Long) {
            if (session !== practiceSession) return
            val total = PracticeScore.of(session.total(), session.mode)
            val expected = if (session.mode == PracticeSession.MODE_WAIT) session.expected(positionMicros, 0).toList() else emptyList()
            _practice.update { it?.copy(total = total, waiting = waiting, expected = expected) }
            pedalCheck?.reach(positionMicros)
            marks?.setTargets(session.gateUs(), expected.toIntArray(), waiting)
            publishMarks()
        }

        override fun onPracticeKey(session: PracticeSession, pitch: Int, result: Int, positionMicros: Long) {
            if (session !== practiceSession) return
            marks?.key(pitch, result != PracticeSession.WRONG, positionMicros, SystemClock.elapsedRealtimeNanos())
            pedalCheck?.reach(positionMicros)
        }

        override fun onPracticePedal(session: PracticeSession, down: Boolean, positionMicros: Long) {
            if (session === practiceSession) pedalCheck?.pedal(down, positionMicros)
        }

        override fun onPracticePass(pass: PracticeSession.Stats) {
            val session = practiceSession ?: return
            val score = PracticeScore.of(pass, session.mode)
            _practice.update { it?.copy(lastPass = score, passes = it.passes + 1) }
            marks?.reset()
            val config = _player.value.practice ?: return
            if (config.progressive && score.graded > 0 && score.accuracy >= PROGRESSIVE_ACCURACY) {
                val speed = _player.value.speedPermille
                if (speed < 1000) setSpeed((speed + PROGRESSIVE_STEP).coerceAtMost(1000))
            }
        }
    })

    private val bridgeCommands = object : PlaybackBridge.Commands {
        override fun playPause() = this@PianoViewModel.playPause()
        override fun pause() = this@PianoViewModel.pauseIfPlaying()
        override fun stop() = this@PianoViewModel.stop()
        override fun seekTo(positionUs: Long) = this@PianoViewModel.seekTo(positionUs)
        override fun skipNext() = this@PianoViewModel.skipNext()
    }

    init {
        PlaybackBridge.commands = bridgeCommands
        controller.setInputLatencyMs(profiles.inputLatencyMs)
        prefs.rhythm()?.let(rhythmPractice::restore)
        viewModelScope.launch {
            // Sliders emit on every pixel: write once they rest.
            rhythmPractice.settings.drop(1).collectLatest { delay(SAVE_RHYTHM_MS); prefs.setRhythm(it) }
        }
        loadLibrary()
    }

    /** Reads the bundled catalog and the course; also the "Thử lại" of the error state. */
    fun loadLibrary() {
        val assets = getApplication<Application>().assets
        _catalogError.value = null
        viewModelScope.launch {
            runCatching { withContext(Dispatchers.IO) { CatalogLoader.load(assets) } }
                .onSuccess { catalog = it; refreshMine() }
                .onFailure { _catalogError.value = "Không đọc được thư viện: ${it.message}" }
            runCatching { withContext(Dispatchers.IO) { Curriculum.load(assets) } }
                .onSuccess { all -> _stages.value = Curriculum.available(all, catalog.mapTo(HashSet()) { it.id }) }
                .onFailure {
                    Log.w("PianoLinkLearn", "curriculum not loaded: ${it.message}")
                    if (_catalogError.value == null) _catalogError.value = "Không đọc được khóa học: ${it.message}"
                }
        }
    }

    fun setThemeMode(mode: ThemeMode) { prefs.themeMode = mode; _themeMode.value = mode }

    // ---- Connection ----
    fun connect() {
        if (transport.isReady() || transport.isScanning()) return
        _connection.update { it.copy(connecting = true, scanning = false, needsPermission = false) }
        transport.connectExisting()
    }
    /** User-initiated foreground connect: tries existing FP-30 first, then runs one bounded BLE-MIDI scan. */
    fun connectWithScan() {
        if (transport.isReady() || transport.isScanning()) return
        _connection.update { it.copy(connecting = true, needsPermission = false) }
        transport.connectWithScan()
    }
    fun connectAfterPermission(canConnect: Boolean, canScan: Boolean) {
        when {
            !canConnect -> permissionDenied()
            canScan -> connectWithScan()
            else -> {
                if (transport.isReady() || transport.isScanning()) return
                _connection.update { it.copy(connecting = true, scanning = false, needsPermission = false) }
                transport.connectExistingWithoutScanPermission()
            }
        }
    }
    /** User-initiated reconnect (e.g. Play while disconnected): allows bounded scan when already granted. */
    private fun reconnectForUserAction() {
        val app = getApplication<Application>()
        val canConnect = app.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED
        val canScan = app.checkSelfPermission(Manifest.permission.BLUETOOTH_SCAN) == PackageManager.PERMISSION_GRANTED
        connectAfterPermission(canConnect = canConnect, canScan = canScan)
    }
    fun cancelScan() {
        transport.cancelScan()
    }
    /** Opt-in BLE-MIDI pairing on the currently connected unbonded FP-30; uses Android's standard OS dialog. */
    fun pairConnectedPiano() {
        val state = _connection.value
        if (!state.ready || state.bonded || state.pairing) return
        // Pairing holds back every MIDI write, so nothing may be sounding or scheduled meanwhile.
        cancelRun()
        cancelGap(releaseHold = true)
        controller.pauseAndDrain(transport::requestPairing)
    }
    /** Stops waiting in-app for an opt-in pairing attempt while keeping TX note playback active. */
    fun cancelPianoPairing() {
        transport.cancelPairing()
    }
    fun permissionDenied() {
        _connection.value = ConnectionState("Cần quyền Thiết bị ở gần để kết nối FP-30.", ready = false, needsPermission = true)
    }

    /**
     * User-driven master volume change. Sends at most one DT1 per 80 ms while dragging,
     * always finishes with the last value, and confirms by reading back; nothing is sent without this call.
     */
    fun setPianoVolume(value: Int) {
        val current = _pianoVolume.value.value
        if (!_connection.value.ready || current == null) return
        val v = value.coerceIn(0, RolandParam.VOLUME_MAX)
        if (v == current) return
        val seq = volumeEditSeq.incrementAndGet()
        _pianoVolume.update { it.copy(value = v) }
        volumeSync.setUserVolume(v, seq)
    }

    /** Re-reads the FP-30's current master volume (and limit if unknown) via whitelisted RQ1 (optionally preceded by CONNECTION=1). */
    fun refreshPianoVolume(announceConnection: Boolean = false, forceAnnounce: Boolean = false) {
        if (_connection.value.ready) volumeSync.refresh(announceConnection, forceAnnounce)
    }

    /** Keys can not be known to be held once the link is gone. Runs on the MIDI thread (listener callbacks). */
    private fun publishMarks() { _sheetMarks.value = marks?.snapshot() ?: PracticeMarks.Snapshot.EMPTY }

    private fun releaseInput() {
        marks?.releaseAll()
        if (!_input.value.anySounding() && _input.value.sustain == 0) return
        inputTracker.releaseAll(SystemClock.elapsedRealtimeNanos())
        _input.value = inputTracker.snapshot()
    }

    /** "Xóa" on the live screen: clears the note trail and counters. */
    fun clearInput() {
        // Same thread as the note feed, so a newer snapshot is never overwritten by an older one.
        controller.onMidiThread {
            inputTracker.clearHistory()
            _input.value = inputTracker.snapshot()
        }
    }

    // ---- Library ----
    fun updateFilter(transform: (LibraryFilter) -> LibraryFilter) = filter.update(transform)
    fun toggleFavorite(id: String) { _favorites.value = prefs.setFavorite(id, id !in _favorites.value) }

    // ---- Learn search, pins and recents ----
    private fun activeLearnProgress(): LearnProgress {
        val id = profiles.currentId
        return learn.takeIf { it.profileId == id } ?: LearnProgress(getApplication(), id)
    }

    fun updateLearnFilter(transform: (LearnFilter) -> LearnFilter) = _learnFilter.update(transform)

    fun clearLearnFilter() { _learnFilter.value = LearnFilter() }

    /** Opens "Học đàn" prefilled with a text query (clearing other filters so every match is visible). */
    fun openLearnWithQuery(query: String) { _learnFilter.value = LearnFilter(query = query.trim()) }

    /** Opens "Học đàn" filtered to favorite lessons (with an optional text [query]). */
    fun openLearnFavorites(query: String = "") { _learnFilter.value = LearnFilter(query = query.trim(), pinnedOnly = true) }

    fun togglePinLesson(lessonId: String) {
        _pinnedLessons.value = activeLearnProgress().togglePinnedLesson(lessonId)
    }

    // ---- Loading ----
    fun open(piece: Piece) {
        if (_queue.value?.currentId != piece.id) clearQueue()
        val current = _player.value
        if (current.loaded?.piece?.id == piece.id || current.loadingId == piece.id) {
            // Opened from the library: it is a piece again, not a lesson.
            if (current.lesson != null) _player.update { it.copy(lesson = null, click = false) }
            return
        }
        load(piece, ::readPiece)
    }

    /** Opens a lesson of "Học đàn": a generated exercise, or a library piece with the lesson's steps. */
    fun openLesson(lesson: Lesson) {
        val ref = Curriculum.find(_stages.value, lesson.id) ?: return
        val piece = if (lesson.libraryId != null) _pieces.value.firstOrNull { it.id == lesson.libraryId } ?: return
            else lesson.toPiece(ref.stage)
        clearQueue()
        val lp = activeLearnProgress()
        _recentLessons.value = lp.touchRecentLesson(lesson.id)
        val current = _player.value
        if (current.loaded?.piece?.id == piece.id && current.loadingId == null) {
            if (current.lesson?.lesson?.id != lesson.id) _player.update { it.copy(lesson = ref, click = lp.click && beatGrid != null) }
            return
        }
        load(piece, ::readPiece, lesson = ref)
    }

    private fun readPiece(piece: Piece, path: String): ByteArray =
        if (piece.kind == UserLibrary.KIND) readAll(userLibrary.file(piece).inputStream())
        else readAll(getApplication<Application>().assets.open("${CatalogLoader.ROOT}/$path"))

    private fun refreshMine() {
        val mine = runCatching { userLibrary.list() }.getOrDefault(emptyList())
        _pieces.value = catalog + mine
    }

    /** Copies a picked MIDI file into "Nhạc của tôi" and opens it. */
    fun importDocument(uri: Uri) {
        cancelGap(releaseHold = true)
        val app = getApplication<Application>()
        _player.update { it.copy(loadingId = "import:$uri", error = null) }
        viewModelScope.launch {
            val result = runCatching {
                withContext(Dispatchers.IO) {
                    val name = runCatching {
                        app.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                            if (c.moveToFirst()) c.getString(0) else null
                        }
                    }.getOrNull() ?: "Bài nhập"
                    val bytes = readAll(app.contentResolver.openInputStream(uri) ?: throw IOException("Không mở được file"))
                    userLibrary.import(name, bytes)
                }
            }
            result.onSuccess { piece ->
                refreshMine()
                _player.update { it.copy(loadingId = null) }
                open(piece)
            }.onFailure { e ->
                _player.update { it.copy(loadingId = null, error = "Không nhập được file MIDI: ${e.message}") }
            }
        }
    }

    fun deleteMine(id: String) {
        if (_player.value.loaded?.piece?.id == id) {
            stop()
            _player.update { it.copy(loaded = null) }
            publish(0, false)
        }
        _favorites.value = prefs.setFavorite(id, false)
        runCatching { userLibrary.delete(id) }
        refreshMine()
    }

    // ---- Queue ----
    /** Plays [pieces] in order (or one shuffled permutation of them) from the top of the first one. */
    fun playAll(pieces: List<Piece>, shuffle: Boolean, title: String) {
        if (pieces.isEmpty()) return
        cancelGap(releaseHold = false)
        synchronized(gapLock) { if (_player.value.mode != TransportMode.IDLE) holdBackground = true }
        val ids = pieces.map { it.id }.distinct()
        _queue.value = PlayQueue(title, if (shuffle) ids.shuffled() else ids, 0, shuffle)
        startQueueItem()
    }

    /** "Bài tiếp" (app or notification): starts the next piece of the queue right away. */
    fun skipNext() {
        val q = _queue.value ?: return
        if (!q.hasNext) return
        cancelGap(releaseHold = false)
        synchronized(gapLock) { if (_player.value.mode != TransportMode.IDLE) holdBackground = true }
        _queue.value = q.copy(index = q.index + 1)
        startQueueItem()
    }

    fun clearQueue() {
        cancelGap(releaseHold = true)
        if (_queue.value == null) return
        _queue.value = null
        releaseBackgroundHold()
    }

    /** Cancels any pending silent pause between queue pieces (e.g. when entering Learn or Live mode). */
    fun cancelQueueGap() = cancelGap(releaseHold = true)

    private fun isQueueGapActive(): Boolean = synchronized(gapLock) { gapJob?.isActive == true }

    private fun syncWaitingNext() {
        val waiting = isQueueGapActive()
        _player.update { if (it.waitingNext == waiting) it else it.copy(waitingNext = waiting) }
    }

    private fun cancelGap(releaseHold: Boolean = false) {
        val job: Job?
        val released: Boolean
        synchronized(gapLock) {
            gapToken++
            job = gapJob
            gapJob = null
            released = releaseHold && holdBackground
            if (released) holdBackground = false
        }
        job?.cancel()
        syncWaitingNext()
        if (released) syncBackground(_live.value.positionUs)
    }

    private fun scheduleQueueGap(owner: String) {
        val previous: Job?
        val token: Long
        synchronized(gapLock) {
            token = ++gapToken
            previous = gapJob
            gapJob = null
            holdBackground = true
        }
        previous?.cancel()
        val job = viewModelScope.launch {
            delay(QUEUE_GAP_MS)
            val proceed = synchronized(gapLock) {
                if (token != gapToken) false
                else {
                    gapJob = null
                    true
                }
            }
            if (!proceed) return@launch
            syncWaitingNext()
            if (_queue.value?.currentId == owner && transport.isReady()) nextInQueue()
            else releaseBackgroundHold()
        }
        val keep = synchronized(gapLock) {
            if (token == gapToken && job.isActive) {
                gapJob = job
                true
            } else {
                if (token == gapToken) holdBackground = false
                false
            }
        }
        if (!keep) job.cancel()
        syncWaitingNext()
    }

    /** End of a queue piece: the next one, or the end of the queue. */
    private fun nextInQueue() {
        val q = _queue.value
        if (q == null || !q.hasNext) {
            _queue.value = null
            releaseBackgroundHold()
            return
        }
        _queue.value = q.copy(index = q.index + 1)
        startQueueItem()
    }

    private fun startQueueItem() {
        val q = _queue.value ?: return
        val piece = _pieces.value.firstOrNull { it.id == q.currentId }
        if (piece == null) { nextInQueue(); return } // removed since the queue was built
        load(piece, ::readPiece, autoplay = true)
    }

    private fun releaseBackgroundHold() {
        val released = synchronized(gapLock) {
            if (!holdBackground) false
            else {
                holdBackground = false
                true
            }
        }
        if (released) syncBackground(_live.value.positionUs)
    }

    private fun load(piece: Piece, read: (Piece, String) -> ByteArray, autoplay: Boolean = false, lesson: LessonRef? = null) {
        val token = ++loadToken
        cancelGap(releaseHold = !autoplay)
        cancelRun()
        // Keep the place of the piece we are leaving (the idle report below must not clear it).
        _player.value.loaded?.let { old ->
            val at = if (_player.value.mode == TransportMode.IDLE) cueUs else lastPositionUs
            if (at > 0) prefs.setPosition(old.piece.id, at)
        }
        endPractice(summary = false)
        _practiceSummary.value = null
        historyPieceId = piece.id
        _practiceHistory.value = history.list(piece.id)
        // The idle report of this stop may arrive after the reset below; serialize on the MIDI thread.
        controller.onMidiThread {
            activeId = null
            forgetOnIdle = false
            rewindOnIdle = true
        }
        controller.stop()
        cueUs = 0; lastPositionUs = 0
        _player.update { it.copy(loadingId = piece.id, error = null, loop = null, loopStartUs = null) }
        viewModelScope.launch {
            val result = runCatching {
                withContext(Dispatchers.IO) {
                    if (piece.hasSheet) LoadedPiece.fromScore(piece, PlnFile.parse(read(piece, piece.notesPath!!)), _player.value.repeats)
                    else LoadedPiece.fromMidi(piece, MidiFile.parse(read(piece, piece.midiPath ?: "")))
                }
            }
            if (token != loadToken) return@launch
            result.onSuccess { loaded ->
                val exercise = piece.kind == Lesson.KIND
                if (!exercise) _recent.value = prefs.touchRecent(piece.id)
                val saved = prefs.position(piece.id)
                // A queue and an exercise always start from the top.
                val resume = if (autoplay || exercise) null else saved.takeIf { it > RESUME_MIN_US && it < loaded.durationUs - RESUME_MIN_US }
                cueUs = resume ?: 0; lastPositionUs = cueUs
                beatGrid = BeatGrid.of(loaded.timeline.measureUs, loaded.durationUs, piece.meter)
                marks = loaded.timeline.takeIf { it.ids.isNotEmpty() }?.let { t ->
                    PracticeMarks(t.onUs, t.endUs, t.pitch, t.hand, t.idIndex, t.measureUs, loaded.durationUs, PracticeMarks.quartersPerBar(piece.meter))
                }
                publishMarks()
                _lessonAward.value = null
                _player.update {
                    // A new piece never inherits practice: its session ended in endPractice above, so the hand is the player's again.
                    it.copy(loaded = loaded, loadingId = null, mode = TransportMode.IDLE, status = "", resumedFromUs = resume, practice = null,
                        lesson = lesson, click = lesson != null && learn.click && beatGrid != null)
                }
                applyPlaybackOptions(loaded)
                publish(cueUs, false)
                if (autoplay) {
                    if (_queue.value?.currentId == piece.id && transport.isReady()) {
                        playPause()
                        // Not connected: playback did not start, so nothing keeps the service alive.
                        if (_player.value.mode == TransportMode.IDLE && !transport.isReady()) releaseBackgroundHold()
                    } else {
                        releaseBackgroundHold()
                    }
                }
            }.onFailure { e ->
                _player.update { it.copy(loadingId = null, error = "Không mở được bản nhạc: ${e.message}") }
                // A broken file must not stall the queue.
                if (autoplay && _queue.value?.currentId == piece.id) nextInQueue()
            }
        }
    }

    private fun readAll(input: InputStream): ByteArray = input.use {
        val out = ByteArrayOutputStream(); val buffer = ByteArray(8192)
        while (true) {
            val n = it.read(buffer); if (n < 0) break
            if (out.size() + n > MAX_FILE_BYTES) throw IOException("File lớn hơn 8 MiB")
            out.write(buffer, 0, n)
        }
        out.toByteArray()
    }

    private fun applyPlaybackOptions(loaded: LoadedPiece) {
        val s = _player.value
        controller.setMutedParts(muteMask())
        controller.setSpeed(s.speedPermille)
        controller.setVelocityPercent(s.velocityPercent)
        controller.setPedalEnabled(s.pedal)
        controller.setLoop(-1, -1)
    }

    fun startRhythmPractice() {
        if (!RhythmGate.canStart(_player.value.mode == TransportMode.IDLE, _countIn.value != null)) return
        metronome.stop()
        rhythmPractice.start()
        // Playback callbacks can race the user action on the MIDI thread.
        if (_player.value.mode != TransportMode.IDLE) rhythmPractice.stop()
    }

    private var rhythmStart: Job? = null

    /** Stops the rhythm, including a start still waiting for the piece to end. */
    fun stopRhythmPractice() {
        rhythmStart?.cancel()
        rhythmStart = null
        rhythmPractice.stop()
    }

    /** "Dừng bài và bắt đầu": ends playback or the count-in, keeping the place in the piece, then starts the rhythm. */
    fun stopPlaybackAndStartRhythm() {
        cancelRun()
        cancelGap(releaseHold = true)
        clearQueue()
        rhythmStart?.cancel()
        rhythmStart = viewModelScope.launch {
            if (_player.value.mode != TransportMode.IDLE) {
                controller.stop()
                withTimeoutOrNull(STOP_TIMEOUT_MS) { _player.first { it.mode == TransportMode.IDLE } } ?: return@launch
            }
            startRhythmPractice()
        }
    }

    // ---- Transport ----
    fun playPause() {
        // Play during the count-in cancels the run instead of starting a second one.
        if (cancelRun()) return
        cancelGap(releaseHold = false)
        val s = _player.value
        val loaded = s.loaded ?: run { releaseBackgroundHold(); return }
        when (s.mode) {
            TransportMode.PLAYING -> controller.pause()
            TransportMode.PAUSED -> if (ensureReady()) {
                val id = loaded.piece.id
                controller.onMidiThread { activeId = id; rewindOnIdle = false; forgetOnIdle = false }
                controller.resume()
            }
            TransportMode.IDLE -> if (ensureReady()) {
                metronome.stop() // the piece has its own beat; two clicks at once only confuse
                val id = loaded.piece.id
                val startAt = cueUs
                _player.update { it.copy(resumedFromUs = null) }
                controller.onMidiThread { activeId = id; rewindOnIdle = false; forgetOnIdle = false }
                controller.play(loaded.performance, startAt)
            } else {
                releaseBackgroundHold()
            }
        }
    }

    /** "Phát từ đầu" on the resume banner. */
    fun restartFromTop() {
        _player.value.loaded?.let { prefs.setPosition(it.piece.id, 0) }
        _player.update { it.copy(resumedFromUs = null) }
        seekTo(0)
    }

    fun dismissResume() = _player.update { it.copy(resumedFromUs = null) }

    private fun ensureReady(): Boolean {
        if (transport.isReady() && _connection.value.pairing) {
            _player.update { it.copy(status = "Đang ghép đôi với đàn · chờ xong rồi phát") }
            return false
        }
        if (transport.isReady()) return true
        _player.update { it.copy(status = "Chưa kết nối đàn · đang thử kết nối lại") }
        reconnectForUserAction()
        return false
    }

    fun stop() {
        cancelRun()
        cancelGap(releaseHold = true)
        cueUs = 0; lastPositionUs = 0
        _player.value.loaded?.let { prefs.setPosition(it.piece.id, 0) }
        _player.update { it.copy(resumedFromUs = null) }
        if (_player.value.mode == TransportMode.IDLE) publish(0, false)
        controller.onMidiThread { rewindOnIdle = true; forgetOnIdle = true }
        controller.stop()
    }

    fun pauseIfPlaying() {
        cancelGap(releaseHold = true)
        if (_player.value.mode == TransportMode.PLAYING) controller.pause()
    }

    fun seekTo(positionUs: Long) {
        cancelGap(releaseHold = true)
        val loaded = _player.value.loaded ?: return
        val target = positionUs.coerceIn(0, loaded.durationUs)
        if (practiceSession != null) { marks?.reset(); publishMarks() }
        when (_player.value.mode) {
            TransportMode.IDLE -> { cueUs = target; lastPositionUs = target; publish(target, false) }
            else -> controller.seek(target)
        }
    }

    fun seekMeasure(measureId: String) {
        val loaded = _player.value.loaded ?: return
        val index = loaded.timeline.measureOccurrence(measureId, _live.value.positionUs)
        if (index >= 0) seekTo(loaded.timeline.measureUs[index])
    }

    fun skip(deltaUs: Long) = seekTo(_live.value.positionUs + deltaUs)

    fun setSpeed(permille: Int) {
        val clamped = permille.coerceIn(PlaybackController.MIN_SPEED_PERMILLE, PlaybackController.MAX_SPEED_PERMILLE)
        _player.update { it.copy(speedPermille = clamped) }
        controller.setSpeed(clamped)
        syncBackground(_live.value.positionUs)
    }

    fun setVelocity(percent: Int) {
        val clamped = percent.coerceIn(25, 200)
        _player.update { it.copy(velocityPercent = clamped) }
        controller.setVelocityPercent(clamped)
    }

    fun toggleHand(hand: Int) {
        val next = _player.value.mutedHands xor (1 shl hand)
        if (next == 0b11) return // keep at least one hand playing
        _player.update { it.copy(mutedHands = next) }
        controller.setMutedParts(muteMask())
    }

    fun setPedal(on: Boolean) { _player.update { it.copy(pedal = on) }; controller.setPedalEnabled(on) }

    fun setRepeats(on: Boolean) {
        prefs.playRepeats = on
        _player.update { it.copy(repeats = on) }
        val loaded = _player.value.loaded ?: return
        if (!loaded.piece.hasSheet || loaded.availableVariants.size < 2) return
        val piece = loaded.piece
        val lesson = _player.value.lesson
        _player.update { it.copy(loaded = null) }
        load(piece, ::readPiece, lesson = lesson)
    }

    /** First tap: loop start at the current measure; second: loop end after the current measure; third: clear. */
    fun cycleLoop() {
        val s = _player.value
        val loaded = s.loaded ?: return
        val position = _live.value.positionUs
        val t = loaded.timeline
        when {
            s.loop != null -> { _player.update { it.copy(loop = null, loopStartUs = null) }; controller.setLoop(-1, -1) }
            s.loopStartUs == null -> {
                val m = t.measureAt(position)
                val start = if (m >= 0) t.measureUs[m] else position
                _player.update { it.copy(loopStartUs = start) }
            }
            else -> {
                val m = t.measureAt(position)
                var end = if (m >= 0) t.measureEndUs(m, loaded.durationUs) else position
                var start = s.loopStartUs
                if (end <= start) {
                    // Cursor is before the start: loop the measure range the other way round.
                    val ms = t.measureAt(start)
                    end = if (ms >= 0) t.measureEndUs(ms, loaded.durationUs) else start + 2_000_000
                    start = if (m >= 0) t.measureUs[m] else position
                }
                end = end.coerceAtMost(loaded.durationUs)
                if (end - start < 250_000) return
                val label = loopLabel(t, start, end)
                _player.update { it.copy(loop = LoopRange(start, end, label), loopStartUs = null) }
                controller.setLoop(start, end)
                if (s.mode != TransportMode.PLAYING || position !in start until end) seekTo(start)
            }
        }
    }

    private fun loopLabel(t: NoteTimeline, start: Long, end: Long): String {
        val a = t.measureAt(start); val b = t.measureAt(end - 1)
        if (a >= 0 && b >= 0 && t.measureNumber[a] > 0 && t.measureNumber[b] > 0) {
            return "Lặp ô ${t.measureNumber[a]} - ${t.measureNumber[b]}"
        }
        return "Lặp ${clock(start)} - ${clock(end)}"
    }

    // ---- Practice ----
    /** Performance parts the user plays: the chosen hands, or every part when the piece has no hands. */
    private fun practiceParts(loaded: LoadedPiece, hands: Int): Int =
        if (loaded.canSplitHands) loaded.partMask(hands) else (1 shl loaded.performance.partCount) - 1

    /** Parts the player must not send: hands muted by the user plus the hands being practised. */
    private fun muteMask(): Int {
        val s = _player.value
        val loaded = s.loaded ?: return 0
        val practised = s.practice?.let { practiceParts(loaded, it.hands) } ?: 0
        return loaded.partMask(s.mutedHands) or practised
    }

    /**
     * Starts practising (or restarts with new options). Playback starts from the cue when idle;
     * the app keeps playing only the other hand, and nothing about the piano's settings changes.
     */
    fun startPractice(config: PracticeConfig) {
        val loaded = _player.value.loaded ?: return
        clearQueue()
        val hands = if (loaded.canSplitHands) config.hands.takeIf { it in 1..3 } ?: 0b01 else 0b11
        val chosen = config.copy(hands = hands)
        val session = PracticeSession(loaded.performance, practiceParts(loaded, hands), chosen.mode)
        if (session.noteCount() == 0) {
            _player.update { it.copy(error = "Tay đã chọn không có nốt nào để tập") }
            return
        }
        endPractice(summary = false)
        _practiceSummary.value = null
        practiceSession = session
        marks?.apply { setHands(if (loaded.canSplitHands) hands else 0b11); setCountLengths(chosen.mode == PracticeSession.MODE_RHYTHM); reset() }
        // After the result of the previous run was read (same thread, queued before this).
        controller.onMidiThread { marks?.clearLengths() }
        val m = marks
        pedalCheck = if (_player.value.lesson?.lesson?.pedal == true && m != null) {
            PedalCheck(loaded.timeline.measureUs, loaded.durationUs) { m.quarterAt(it) }
        } else null
        publishMarks()
        _player.update { it.copy(practice = chosen, error = null) }
        _practice.value = PracticeProgress(chosen, session.noteCount())
        controller.setMutedParts(muteMask())
        controller.setPractice(session)
        if (_player.value.mode == TransportMode.IDLE) playPause()
    }

    /** "Tắt luyện tập": keeps the transport as it is and gives the practised hands back to the player. */
    fun stopPractice() {
        endPractice(summary = true)
        _player.update { it.copy(practice = null) }
        controller.setMutedParts(muteMask())
    }

    fun dismissPracticeSummary() { _practiceSummary.value = null; _lessonAward.value = null }

    /** "Tập lại" on the summary: same options, from the loop start or the top. */
    fun practiceAgain() {
        val config = _player.value.practice ?: _practiceSummary.value?.let { PracticeConfig(it.mode, it.hands) } ?: return
        _practiceSummary.value = null
        _lessonAward.value = null
        if (_player.value.lesson != null) { startRun(config); return }
        val from = _player.value.loop?.startUs ?: 0L
        if (_player.value.mode == TransportMode.IDLE) { cueUs = from; lastPositionUs = from; publish(from, false) }
        else seekTo(from)
        startPractice(config)
    }

    private fun endPractice(summary: Boolean) {
        val session = practiceSession ?: return
        val pieceId = _player.value.loaded?.piece?.id ?: return
        val hands = _player.value.practice?.hands ?: 0b11
        val speed = _player.value.speedPermille
        val lesson = starLesson()
        val pedal = pedalCheck
        pedalCheck = null
        practiceSession = null
        _practice.value = null
        marks?.reset()
        publishMarks()
        controller.setPractice(null)
        // Counters are owned by the MIDI thread; read them there, after any key already queued.
        controller.onMidiThread { record(session, pieceId, hands, speed, session.complete(), summary, lesson, pedal) }
    }

    /** The lesson a run counts for. A looped section is practice, not a pass of the whole lesson. */
    private fun starLesson(): Lesson? = _player.value.takeIf { it.loop == null }?.lesson?.lesson

    /** End of a run (stop or the end of the piece) while practising: save it, the next run starts fresh. MIDI thread. */
    private fun endPracticeRun(complete: Boolean, summary: Boolean) {
        val session = practiceSession ?: return
        val s = _player.value
        val pieceId = s.loaded?.piece?.id ?: return
        if (complete) session.closeBefore(Long.MAX_VALUE) // the last notes' late window outlives the piece
        record(session, pieceId, s.practice?.hands ?: 0b11, s.speedPermille, complete || session.complete(), summary, starLesson(), pedalCheck)
        pedalCheck?.reset()
        session.reset()
        marks?.reset()
        publishMarks()
        _practice.update { it?.copy(total = PracticeScore(), lastPass = null, passes = 0, waiting = false, expected = emptyList()) }
    }

    private fun record(session: PracticeSession, pieceId: String, hands: Int, speed: Int, complete: Boolean, summary: Boolean,
                       lesson: Lesson? = null, pedal: PedalCheck? = null) {
        val stats = session.total()
        val lengths = marks?.lengthCounts() ?: intArrayOf(0, 0)
        marks?.clearLengths()
        val pedalCounts = pedal?.counts() ?: intArrayOf(0, 0)
        if (stats.graded() == 0) return
        if (lesson != null) {
            // Skipped notes are not graded, so the score also has to cover the whole exercise.
            val covered = if (session.noteCount() > 0) minOf(100, stats.correct * 100 / session.noteCount()) else 0
            val accuracy = minOf(stats.accuracy(), covered)
            val onTime = stats.onTimePercent(session.mode)
            val earned = LearnProgress.starsFor(complete, session.mode, hands, lesson.hands, accuracy, onTime, speed)
            val best = learn.award(lesson.id, earned)
            _stars.value = learn.stars()
            // The review plan only follows complete runs in time with every hand of the lesson.
            if (complete && session.mode == PracticeSession.MODE_RHYTHM && hands and lesson.hands == lesson.hands) {
                learn.review(lesson.id, earned, System.currentTimeMillis())
                _reviews.value = learn.reviews()
            }
            val all = LessonSteps.of(lesson)
            val step = all.firstOrNull { it.key == LessonSteps.key(PracticeConfig(session.mode, hands)) }
            val passed = step != null && LessonSteps.passed(complete, session.mode, accuracy, onTime, speed)
            if (passed) _steps.value = _steps.value + (lesson.id to learn.passStep(lesson.id, step!!.key))
            val done = _steps.value[lesson.id].orEmpty()
            // After a pass, the next step not passed yet; otherwise the steps after this one come first.
            val practised = all.filter { it.config != null }
            val next = if (passed) LessonSteps.next(practised.dropWhile { it !== step }.drop(1), done) ?: LessonSteps.next(practised, done) else null
            if (summary) _lessonAward.value = LessonAward(lesson.id, earned, best, step, passed, next)
        }
        val result = PracticeResult(
            atMillis = System.currentTimeMillis(),
            mode = session.mode,
            hands = hands,
            speedPermille = speed,
            score = PracticeScore.of(stats, session.mode).copy(
                heldOk = lengths[0], heldShort = lengths[1], pedalOk = pedalCounts[0], pedalBars = pedalCounts[1],
            ),
            complete = complete,
        )
        val saved = history.add(pieceId, result)
        if (historyPieceId == pieceId) _practiceHistory.value = saved
        if (summary) _practiceSummary.value = result
    }

    private fun publish(positionUs: Long, playing: Boolean) {
        val loaded = _player.value.loaded
        if (loaded == null) { _live.value = LiveFrame.EMPTY; return }
        val t = loaded.timeline
        val active = t.activeAt(positionUs)
        val keys = ByteArray(128)
        for (i in active) {
            val pitch = t.pitch[i].toInt()
            val bit = when (t.hand[i].toInt()) { HAND_RIGHT -> 1; HAND_LEFT -> 2; else -> 3 }
            keys[pitch] = (keys[pitch].toInt() or bit).toByte()
        }
        _live.value = LiveFrame(positionUs, SystemClock.elapsedRealtimeNanos(), playing, _player.value.speedPermille,
            active, keys, t.measureAt(positionUs))
    }

    // ---- Learners ----
    /** Changes who is learning. A practice run in progress is saved for the previous learner first. */
    fun switchLearner(id: String) {
        if (id == profiles.currentId || _learners.value.none { it.id == id }) return
        if (practiceSession != null) stopPractice()
        profiles.currentId = id
        _learner.value = profiles.current()
        val app = getApplication<Application>()
        // After any result still being saved on the MIDI thread for the previous learner.
        controller.onMidiThread {
            if (profiles.currentId != id) return@onMidiThread
            learn = LearnProgress(app, id)
            history = PracticeHistory(app, id)
            _stars.value = learn.stars()
            _steps.value = learn.steps()
            _reviews.value = learn.reviews()
            _pinnedLessons.value = learn.pinnedLessons()
            _recentLessons.value = learn.recentLessons()
            _countInEnabled.value = learn.countIn
            _lessonAward.value = null
            historyPieceId?.let { _practiceHistory.value = history.list(it) }
        }
    }

    fun addLearner(name: String) {
        val added = profiles.add(name)
        _learners.value = profiles.all()
        switchLearner(added.id)
    }

    fun renameLearner(id: String, name: String) {
        profiles.rename(id, name)
        _learners.value = profiles.all()
        _learner.value = profiles.current()
    }

    /** Deletes a learner and their progress; the first learner stays. */
    fun removeLearner(id: String) {
        if (id == LearnerProfiles.MAIN) return
        if (id == profiles.currentId) switchLearner(LearnerProfiles.MAIN)
        val app = getApplication<Application>()
        controller.onMidiThread {
            profiles.remove(app, id)
            _learners.value = profiles.all()
        }
    }

    // ---- Bluetooth delay ----
    /**
     * Plays [PROBE_BEATS] short high notes on the piano; the user strikes any key with each. Only
     * when nothing plays, and only because the user asked: the notes are ordinary Note On/Off.
     */
    fun startLatencyTest() {
        if (probing) return
        if (_player.value.mode != TransportMode.IDLE || runJob != null) {
            _latencyTest.value = LatencyTest(failed = "Dừng bài đang phát rồi đo lại.")
            return
        }
        if (!_connection.value.ready) {
            reconnectForUserAction()
            _latencyTest.value = LatencyTest(failed = "Chưa kết nối đàn. Chờ kết nối xong rồi bấm Đo lại.")
            return
        }
        if (_connection.value.pairing) {
            _latencyTest.value = LatencyTest(failed = "Đang ghép đôi với đàn. Chờ xong rồi bấm Đo lại.")
            return
        }
        cancelGap(releaseHold = true)
        metronome.stop()
        probing = true
        _latencyTest.value = LatencyTest(running = true, beats = PROBE_BEATS)
        controller.startProbe(PROBE_PITCH, PROBE_BEATS, PROBE_INTERVAL_MS, object : PlaybackController.ProbeListener {
            override fun onProbeBeat(beat: Int, beats: Int, keys: Int) {
                _latencyTest.update { it?.copy(beat = beat, beats = beats, keys = keys) }
            }
            override fun onProbeDone(beatNanos: LongArray, keyNanos: LongArray, completed: Boolean) {
                probing = false
                if (!completed) {
                    _latencyTest.update { if (it == null) null else LatencyTest(failed = "Chưa đo được: kiểm tra kết nối với đàn rồi thử lại.") }
                    return
                }
                _latencyTest.value = LatencyTest(beat = beatNanos.size, beats = beatNanos.size, keys = keyNanos.size,
                    result = LatencyEstimate.estimate(beatNanos, keyNanos, PROBE_WARMUP))
            }
        })
    }

    fun closeLatencyTest() {
        if (probing) controller.stopProbe()
        _latencyTest.value = null
    }

    /** Keeps [ms] as this device's delay (0 turns the correction off). */
    fun saveLatency(ms: Int) {
        val v = ms.coerceIn(0, LatencyEstimate.MAX_MS)
        profiles.inputLatencyMs = v
        _latencyMs.value = v
        controller.setInputLatencyMs(v)
        _latencyTest.value = null
    }

    // ---- Learn: runs, click and count-in ----
    /** Stops a pending run (count-in included). True when a count-in was cancelled. */
    private fun cancelRun(): Boolean {
        val counting = _countIn.value != null
        runJob?.cancel()
        runJob = null
        if (counting) { _countIn.value = null; click.cancel() }
        return counting
    }

    fun setClick(on: Boolean) {
        if (_player.value.lesson != null) learn.click = on
        _player.update { it.copy(click = on && beatGrid != null) }
    }

    fun setCountIn(on: Boolean) { learn.countIn = on; _countInEnabled.value = on }

    /** True when the loaded piece has measures, so the click can follow its beats. */
    val canClick: Boolean get() = beatGrid != null

    /**
     * A lesson step from the top (or the loop start): [config] null plays the model on the piano,
     * otherwise the user plays the chosen hands and is graded. Rhythm runs and the model get a
     * one-bar count-in on this device's speaker first.
     */
    fun startRun(config: PracticeConfig?) {
        val loaded = _player.value.loaded ?: return
        cancelGap(releaseHold = true)
        if (!ensureReady()) return
        clearQueue()
        cancelRun()
        metronome.stop()
        runJob = viewModelScope.launch {
            endPractice(summary = false)
            _practiceSummary.value = null
            _lessonAward.value = null
            _player.update { it.copy(practice = null, resumedFromUs = null) }
            controller.setMutedParts(muteMask())
            if (_player.value.mode != TransportMode.IDLE) {
                controller.onMidiThread { rewindOnIdle = true; forgetOnIdle = true }
                controller.stop()
                withTimeoutOrNull(STOP_TIMEOUT_MS) { _player.first { it.mode == TransportMode.IDLE } } ?: return@launch
                delay(40) // let the idle report finish publishing its position
            }
            val from = _player.value.loop?.startUs ?: 0L
            cueUs = from; lastPositionUs = from
            publish(from, false)
            if (config?.mode != PracticeSession.MODE_WAIT) countIn(from)
            if (_player.value.loaded !== loaded) return@launch
            runJob = null
            if (config != null) startPractice(config) else {
                _player.value.lesson?.lesson?.id?.let { id -> _steps.value = _steps.value + (id to learn.passStep(id, LessonSteps.LISTEN)) }
                playPause()
            }
        }
    }

    /** One bar of clicks with the big beat number, when the count-in is on and the piece has measures. */
    private suspend fun countIn(fromUs: Long) {
        val grid = beatGrid ?: return
        if (!_countInEnabled.value) return
        val beatMs = (grid.beatUs / _player.value.speedPermille).coerceIn(150, 3000)
        val beats = countInBeats(grid, fromUs)
        val start = SystemClock.elapsedRealtime()
        for (b in 1..beats) {
            _countIn.value = CountIn(b, beats)
            if (b == 1) rhythmPractice.stop()
            click.play(accent = b == 1)
            delay((start + b * beatMs - SystemClock.elapsedRealtime()).coerceAtLeast(0))
        }
        _countIn.value = null
    }

    /**
     * "Bắt đầu tập" of the practice sheet. Playing in time from a stop gets the count-in first, and the
     * click when the app has no hand left to play, so the player has a beat to follow.
     */
    fun beginPractice(config: PracticeConfig) {
        val loaded = _player.value.loaded ?: return
        cancelGap(releaseHold = true)
        val rhythm = config.mode == PracticeSession.MODE_RHYTHM
        if (!rhythm || _player.value.mode != TransportMode.IDLE || beatGrid == null) { startPractice(config); return }
        if (!ensureReady()) return
        clearQueue()
        cancelRun()
        metronome.stop()
        val silent = !loaded.canSplitHands || config.hands == 0b11
        if (silent && !_player.value.click) setClick(true)
        runJob = viewModelScope.launch {
            countIn(cueUs)
            if (_player.value.loaded !== loaded) return@launch
            runJob = null
            startPractice(config)
        }
    }

    /** One bar; a piece that starts with a pickup gets the beats before the pickup (plus a bar when that is too short). */
    private fun countInBeats(grid: BeatGrid, fromUs: Long): Int {
        if (fromUs > 0 || grid.size == 0 || grid.accent[0]) return grid.beatsPerBar
        val pickup = grid.accent.indexOfFirst { it }.let { if (it < 0) 0 else it }
        val lead = grid.beatsPerBar - pickup
        return if (lead >= 2) lead else lead + grid.beatsPerBar
    }

    /** Queues the clicks of the next few milliseconds. MIDI thread, on every position report while playing. */
    private fun scheduleClicks(positionUs: Long) {
        val s = _player.value
        val grid = beatGrid
        if (grid == null || !s.click || s.practice?.mode == PracticeSession.MODE_WAIT) { clickPositionUs = -1; return }
        val last = clickPositionUs
        if (last < 0 || positionUs < last || positionUs - last > CLICK_JUMP_US) {
            // Start, seek or loop: find the next beat again; a beat just behind us still sounds.
            click.cancel()
            nextBeat = grid.firstAtOrAfter(positionUs - CLICK_LATE_US)
        }
        clickPositionUs = positionUs
        val speed = s.speedPermille
        val horizonUs = positionUs + CLICK_AHEAD_MS * speed
        while (nextBeat < grid.size && grid.us[nextBeat] <= horizonUs) {
            click.play(grid.accent[nextBeat], (grid.us[nextBeat] - positionUs) / speed)
            nextBeat++
        }
    }

    // ---- The piano's own metronome ----
    /** Reads the FP-30 metronome state (read-only). */
    fun refreshPianoMetronome() { if (_connection.value.ready) transport.requestMetronome() }

    /** User pressed "Bật/Tắt trên đàn": toggles the piano's metronome, then reads back what it did. */
    fun togglePianoMetronome() {
        if (!_connection.value.ready) return
        transport.toggleMetronome()
        confirmPianoMetronome()
    }

    /** User pressed "Gửi tempo sang đàn". */
    fun sendPianoTempo(bpm: Int) {
        if (!_connection.value.ready) return
        transport.writeTempo(bpm.coerceIn(RolandParam.TEMPO_MIN, RolandParam.TEMPO_MAX))
        confirmPianoMetronome()
    }

    /** User released the click level slider. */
    fun setPianoMetronomeVolume(value: Int) {
        if (!_connection.value.ready) return
        val v = value.coerceIn(0, RolandParam.METRONOME_VOLUME_MAX)
        _pianoMetronome.update { it.copy(volume = v) }
        transport.writeMetronomeVolume(v)
        confirmPianoMetronome()
    }

    private fun confirmPianoMetronome() {
        viewModelScope.launch { delay(300); transport.requestMetronome() }
    }

    /** The activity left the screen: stop any foreground BLE scan, free metronome, and pending count-in. */
    fun onHidden() {
        stopRhythmPractice()
        transport.cancelScan()
        metronome.stop()
        cancelRun()
    }

    // ---- Background playback ----
    /** Mirrors the transport into [PlaybackBridge]; the foreground service follows it and stops when idle. */
    private fun syncBackground(positionUs: Long): Boolean {
        val s = _player.value
        val loaded = s.loaded
        if (loaded == null || s.mode == TransportMode.IDLE) {
            val (holding, inGap) = synchronized(gapLock) { holdBackground to (gapJob?.isActive == true) }
            if (!holding) return PlaybackBridge.publish(null)
            if (loaded != null && inGap) {
                val piece = loaded.piece
                val q = _queue.value?.takeIf { it.currentId == piece.id }
                return PlaybackBridge.publish(PlaybackBridge.NowPlaying(
                    id = piece.id,
                    title = piece.title,
                    subtitle = listOf(piece.composer, piece.subtitle()).filter { it.isNotBlank() }.joinToString(" · "),
                    mode = TransportMode.PAUSED,
                    positionUs = 0,
                    durationUs = loaded.durationUs,
                    speedPermille = s.speedPermille,
                    queueLabel = q?.label,
                    hasNext = q?.hasNext == true,
                    waitingNext = true,
                ))
            }
            return true
        }
        val piece = loaded.piece
        val q = _queue.value?.takeIf { it.currentId == piece.id }
        return PlaybackBridge.publish(PlaybackBridge.NowPlaying(
            id = piece.id,
            title = piece.title,
            subtitle = listOf(piece.composer, piece.subtitle()).filter { it.isNotBlank() }.joinToString(" · "),
            mode = s.mode,
            positionUs = positionUs,
            durationUs = loaded.durationUs,
            speedPermille = s.speedPermille,
            queueLabel = q?.label,
            hasNext = q?.hasNext == true,
        ))
    }

    private fun startBackgroundService() {
        val app = getApplication<Application>()
        // Play is always started from the visible app, so this is a foreground-allowed start.
        runCatching { app.startForegroundService(Intent(app, PlaybackService::class.java)) }
            .onFailure { Log.w("PianoLinkPlayer", "background service not started: ${it.javaClass.simpleName}") }
    }

    override fun onCleared() {
        cancelGap(releaseHold = false)
        synchronized(gapLock) { holdBackground = false }
        if (PlaybackBridge.commands === bridgeCommands) {
            PlaybackBridge.commands = null
            PlaybackBridge.publish(null)
        }
        metronome.stop()
        click.release()
        rhythmPractice.release()
        controller.shutdown(transport::close)
        super.onCleared()
    }

    companion object {
        const val MAX_FILE_BYTES = 8 * 1024 * 1024
        private const val RESUME_MIN_US = 5_000_000L
        private const val SAVE_EVERY_NANOS = 5_000_000_000L
        private const val QUEUE_GAP_MS = 10_000L
        private const val PROGRESSIVE_ACCURACY = 90
        private const val PROGRESSIVE_STEP = 50
        private const val STOP_TIMEOUT_MS = 3000L
        private const val SAVE_RHYTHM_MS = 400L
        /** Delay test: C6, high enough to stand apart from the keys the user strikes. */
        private const val PROBE_PITCH = 84
        const val PROBE_BEATS = 12
        private const val PROBE_INTERVAL_MS = 750L
        /** Clicks at the start while the user finds the pulse; not counted. */
        const val PROBE_WARMUP = 4
        /** Wall time a click is queued ahead of its beat; position reports come every 33 ms. */
        private const val CLICK_AHEAD_MS = 60L
        private const val CLICK_LATE_US = 30_000L
        private const val CLICK_JUMP_US = 1_000_000L
        fun clock(us: Long): String {
            val total = (us / 1_000_000).coerceAtLeast(0)
            return "%d:%02d".format(total / 60, total % 60)
        }
    }
}
