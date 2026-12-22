package com.alittlewin.pianolink

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.alittlewin.pianolink.app.PianoViewModel
import com.alittlewin.pianolink.app.TransportMode
import com.alittlewin.pianolink.learn.Lesson
import com.alittlewin.pianolink.learn.RhythmStatus
import com.alittlewin.pianolink.library.Piece
import com.alittlewin.pianolink.ui.AboutScreen
import com.alittlewin.pianolink.ui.AppShell
import com.alittlewin.pianolink.ui.ConnectionSheet
import com.alittlewin.pianolink.ui.HomeScreen
import com.alittlewin.pianolink.ui.LearnScreen
import com.alittlewin.pianolink.ui.LibraryScreen
import com.alittlewin.pianolink.ui.LiveScreen
import com.alittlewin.pianolink.ui.MiniPlayer
import com.alittlewin.pianolink.ui.PianoLinkTheme
import com.alittlewin.pianolink.ui.Place
import com.alittlewin.pianolink.ui.PlayerScreen
import com.alittlewin.pianolink.ui.ScoreWebHost
import com.alittlewin.pianolink.ui.SettingsScreen
import com.alittlewin.pianolink.ui.isDark
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private val vm: PianoViewModel by viewModels()
    private lateinit var scoreHost: ScoreWebHost

    // enableEdgeToEdge keeps the styles of its first call and applies them again on every
    // configuration change, so that call must already read the app's theme, not the device's.
    private var darkBars = false
    private val barStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT) { darkBars }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(barStyle, barStyle)
        super.onCreate(savedInstanceState)
        scoreHost = ScoreWebHost(this)
        scoreHost.onMeasureTap = vm::seekMeasure
        scoreHost.setTint(vm.prefs.handTint)
        scoreHost.setFollow(vm.prefs.followScore)
        scoreHost.setScale(vm.prefs.sheetScale)
        setContent {
            val mode by vm.themeMode.collectAsStateWithLifecycle()
            val dark = isDark(mode)
            // The system bar icons follow the app's theme, which may differ from the device's.
            SideEffect {
                darkBars = dark
                enableEdgeToEdge(barStyle, barStyle)
            }
            PianoLinkTheme(dark) { Root(vm, scoreHost) }
        }
    }

    override fun onStop() {
        super.onStop()
        // The free metronome and a count-in click on this device only while the app is on screen.
        if (!isChangingConfigurations) vm.onHidden()
    }

    override fun onDestroy() {
        scoreHost.destroy()
        super.onDestroy()
    }
}

@Composable
private fun Root(vm: PianoViewModel, host: ScoreWebHost) {
    // One of the four places is always underneath; the player and the settings open over it.
    var place by rememberSaveable { mutableStateOf(Place.HOME) }
    var showPlayer by rememberSaveable { mutableStateOf(false) }
    var showSettings by rememberSaveable { mutableStateOf(false) }
    var showAbout by rememberSaveable { mutableStateOf(false) }
    var showPiano by rememberSaveable { mutableStateOf(false) }
    val connection by vm.connection.collectAsStateWithLifecycle()
    val rhythm by vm.rhythmPractice.status.collectAsStateWithLifecycle()
    val player by vm.player.collectAsStateWithLifecycle()
    val metronome by vm.metronome.state.collectAsStateWithLifecycle()
    val view = LocalView.current
    val context = view.context

    val connectPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) vm.connect() else vm.permissionDenied()
    }
    val userConnectPermissions = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        val canConnect = context.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED
        val canScan = context.checkSelfPermission(Manifest.permission.BLUETOOTH_SCAN) == PackageManager.PERMISSION_GRANTED
        vm.connectAfterPermission(canConnect = canConnect, canScan = canScan)
    }
    // Startup only checks existing bonded/connected FP-30; never scans automatically.
    val autoConnect = {
        if (context.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED) vm.connect()
        else connectPermission.launch(Manifest.permission.BLUETOOTH_CONNECT)
    }
    // User-initiated foreground connect may run one bounded BLE-MIDI scan when BLUETOOTH_SCAN is granted.
    val connect = {
        val missing = buildList {
            if (context.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED) {
                add(Manifest.permission.BLUETOOTH_CONNECT)
            }
            if (context.checkSelfPermission(Manifest.permission.BLUETOOTH_SCAN) != PackageManager.PERMISSION_GRANTED) {
                add(Manifest.permission.BLUETOOTH_SCAN)
            }
        }
        if (missing.isEmpty()) vm.connectWithScan()
        else userConnectPermissions.launch(missing.toTypedArray())
    }
    val openDocument = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) { vm.importDocument(uri); showPlayer = true }
    }
    LaunchedEffect(Unit) { autoConnect() }

    // Background playback shows a media notification; ask once, the first time something plays.
    val notificationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    LaunchedEffect(player.mode) {
        if (player.mode == TransportMode.PLAYING && !vm.prefs.askedNotifications &&
            context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            vm.prefs.askedNotifications = true
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    // The only place that sets the flag: Live stays awake while watching or keeping the beat.
    val live = place == Place.LIVE && !showPlayer && !showSettings
    DisposableEffect(player.mode, metronome.running, live) {
        view.keepScreenOn = player.mode == TransportMode.PLAYING || metronome.running || live
        onDispose { }
    }

    val rhythmRunning = rhythm == RhythmStatus.STARTING || rhythm == RhythmStatus.PLAYING
    val goTo = { target: Place ->
        if (place == Place.LIVE && target != Place.LIVE) vm.stopRhythmPractice()
        // Someone about to play the piano should not have the next queued piece start under their hands.
        if (target == Place.LIVE) vm.cancelQueueGap()
        place = target
    }
    // One tap on the piano button both shows the state and starts connecting.
    val openPiano = {
        showPiano = true
        if (!connection.ready && !connection.connecting && !connection.scanning) connect()
    }
    val open = { piece: Piece -> vm.open(piece); showPlayer = true }
    val openLesson = { lesson: Lesson -> vm.openLesson(lesson); showPlayer = true }
    val settings = { showSettings = true }

    BackHandler(enabled = showPlayer || showSettings || place != Place.HOME) {
        when {
            showPlayer -> showPlayer = false
            showAbout -> showAbout = false
            showSettings -> showSettings = false
            // The navigation is hidden while the beat runs: Back brings it back first.
            place == Place.LIVE && rhythmRunning -> vm.stopRhythmPractice()
            else -> goTo(Place.HOME)
        }
    }

    val saved = rememberSaveableStateHolder()
    when {
        showPlayer -> Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            PlayerScreen(vm, host, onConnect = connect, onPiano = openPiano, onBack = { showPlayer = false })
        }
        showSettings -> Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Box(Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))) {
                if (showAbout) AboutScreen(vm) { showAbout = false }
                else SettingsScreen(vm, host, onConnect = connect, onAbout = { showAbout = true }) { showSettings = false }
            }
        }
        else -> AppShell(
            place = place,
            onPlace = goTo,
            showNavigation = !(place == Place.LIVE && rhythmRunning),
            miniPlayer = if (place != Place.LIVE && (player.loaded != null || player.loadingId != null)) {
                { MiniPlayer(vm, onPiano = openPiano, onShowPlayer = { showPlayer = true }) }
            } else null,
        ) {
            saved.SaveableStateProvider(place.name) {
                when (place) {
                    Place.HOME -> HomeScreen(
                        vm, onPiano = openPiano, onSettings = settings, onOpen = open, onOpenLesson = openLesson,
                        onRhythm = { goTo(Place.LIVE); vm.stopPlaybackAndStartRhythm() },
                        onLibrary = { vm.updateFilter(it); goTo(Place.LIBRARY) },
                        onLearn = { goTo(Place.LEARN) },
                        onLearnFavorites = { vm.openLearnFavorites(); goTo(Place.LEARN) },
                    )
                    Place.LIBRARY -> LibraryScreen(
                        vm, onPiano = openPiano, onSettings = settings, onOpen = open, onOpenLesson = openLesson,
                        onPlayAll = { pieces, shuffle, title -> vm.playAll(pieces, shuffle, title); showPlayer = true },
                        onOpenFile = { openDocument.launch(arrayOf("audio/midi", "audio/x-midi", "audio/mid", "application/x-midi", "application/octet-stream")) },
                        onLearnWithQuery = { vm.openLearnWithQuery(it); goTo(Place.LEARN) },
                        onLearnFavorites = { vm.openLearnFavorites(it); goTo(Place.LEARN) },
                    )
                    Place.LEARN -> LearnScreen(vm, onPiano = openPiano, onSettings = settings, onConnect = connect, onOpen = openLesson)
                    Place.LIVE -> LiveScreen(vm, onPiano = openPiano, onSettings = settings)
                }
            }
        }
    }
    if (showPiano) ConnectionSheet(vm, onConnect = connect) { showPiano = false }
}
