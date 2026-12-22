package com.alittlewin.pianolink

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.alittlewin.pianolink.app.PianoViewModel
import com.alittlewin.pianolink.app.TransportMode
import com.alittlewin.pianolink.ui.AboutScreen
import com.alittlewin.pianolink.ui.LearnScreen
import com.alittlewin.pianolink.ui.LibraryScreen
import com.alittlewin.pianolink.ui.LiveScreen
import com.alittlewin.pianolink.ui.PianoLinkTheme
import com.alittlewin.pianolink.ui.PlayerScreen
import com.alittlewin.pianolink.ui.ScoreWebHost

class MainActivity : ComponentActivity() {
    private val vm: PianoViewModel by viewModels()
    private lateinit var scoreHost: ScoreWebHost

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        scoreHost = ScoreWebHost(this)
        scoreHost.onMeasureTap = vm::seekMeasure
        scoreHost.setTint(vm.prefs.handTint)
        scoreHost.setFollow(vm.prefs.followScore)
        scoreHost.setScale(vm.prefs.sheetScale)
        setContent { PianoLinkTheme { Root(vm, scoreHost) } }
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

private enum class Screen { LIBRARY, PLAYER, ABOUT, LIVE, LEARN }

@Composable
private fun Root(vm: PianoViewModel, host: ScoreWebHost) {
    var screen by rememberSaveable { mutableStateOf(Screen.LIBRARY) }
    var playerReturnScreen by rememberSaveable { mutableStateOf(Screen.LIBRARY) }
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
        if (uri != null) { vm.importDocument(uri); playerReturnScreen = Screen.LIBRARY; screen = Screen.PLAYER }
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

    DisposableEffect(player.mode, metronome.running) {
        view.keepScreenOn = player.mode == TransportMode.PLAYING || metronome.running
        onDispose { }
    }

    // Return to whichever screen opened the player (Learn vs Library, including course search results).
    val leavePlayer = { screen = playerReturnScreen }
    val leaveLive = { vm.rhythmPractice.stop(); screen = Screen.LIBRARY }
    BackHandler(enabled = screen != Screen.LIBRARY) {
        when (screen) {
            Screen.PLAYER -> leavePlayer()
            Screen.LIVE -> leaveLive()
            else -> screen = Screen.LIBRARY
        }
    }

    when (screen) {
        Screen.LIBRARY -> LibraryScreen(
            vm = vm,
            onConnect = connect,
            onOpen = { vm.open(it); playerReturnScreen = Screen.LIBRARY; screen = Screen.PLAYER },
            onOpenLesson = { vm.openLesson(it); playerReturnScreen = Screen.LIBRARY; screen = Screen.PLAYER },
            onPlayAll = { pieces, shuffle, title -> vm.playAll(pieces, shuffle, title); playerReturnScreen = Screen.LIBRARY; screen = Screen.PLAYER },
            onShowPlayer = { playerReturnScreen = Screen.LIBRARY; screen = Screen.PLAYER },
            onOpenFile = { openDocument.launch(arrayOf("audio/midi", "audio/x-midi", "audio/mid", "application/x-midi", "application/octet-stream")) },
            onAbout = { screen = Screen.ABOUT },
            onLive = { vm.cancelQueueGap(); screen = Screen.LIVE },
            onLearn = { vm.cancelQueueGap(); screen = Screen.LEARN },
            onLearnWithQuery = { query -> vm.cancelQueueGap(); vm.openLearnWithQuery(query); screen = Screen.LEARN },
            onLearnFavorites = { query -> vm.cancelQueueGap(); vm.openLearnFavorites(query); screen = Screen.LEARN },
        )
        Screen.PLAYER -> PlayerScreen(vm = vm, host = host, onConnect = connect, onBack = leavePlayer)
        Screen.LEARN -> LearnScreen(
            vm = vm,
            onConnect = connect,
            onOpen = { vm.openLesson(it); playerReturnScreen = Screen.LEARN; screen = Screen.PLAYER },
            onBack = { screen = Screen.LIBRARY },
        )
        Screen.ABOUT -> AboutScreen(vm = vm, onBack = { screen = Screen.LIBRARY })
        Screen.LIVE -> LiveScreen(vm = vm, onConnect = connect, onBack = leaveLive)
    }
}
