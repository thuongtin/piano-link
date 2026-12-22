package com.alittlewin.pianolink.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Piano
import androidx.compose.material.icons.rounded.School
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.alittlewin.pianolink.app.ConnectionState

/** The four places of the app. They are peers: each is one tap from the others. */
enum class Place(val label: String, val icon: ImageVector) {
    HOME("Trang chủ", Icons.Rounded.Home),
    LIBRARY("Thư viện", Icons.Rounded.LibraryMusic),
    LEARN("Học đàn", Icons.Rounded.School),
    LIVE("Trực tiếp", Icons.Rounded.Piano),
}

/**
 * Frame around the four places: a rail beside the content when there is width for it, a bar below it otherwise.
 * Screens draw their own header, so they only have to keep clear of the status bar.
 */
@Composable
fun AppShell(
    place: Place,
    onPlace: (Place) -> Unit,
    showNavigation: Boolean,
    miniPlayer: (@Composable () -> Unit)?,
    content: @Composable () -> Unit,
) {
    val rail = windowSize().twoPane
    val colors = MaterialTheme.colorScheme
    Surface(Modifier.fillMaxSize(), color = colors.background) {
        Row(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))) {
            if (rail && showNavigation) PlaceRail(place, onPlace)
            Column(Modifier.weight(1f).fillMaxHeight()) {
                Box(Modifier.weight(1f).fillMaxWidth()) { content() }
                miniPlayer?.invoke()
                if (!rail && showNavigation) PlaceBar(place, onPlace)
                else Spacer(Modifier.navigationBarsPadding())
            }
        }
    }
}

@Composable
private fun PlaceRail(place: Place, onPlace: (Place) -> Unit) {
    NavigationRail(containerColor = MaterialTheme.colorScheme.surfaceContainerLow) {
        Spacer(Modifier.weight(1f))
        Place.entries.forEach { p ->
            NavigationRailItem(
                selected = p == place,
                onClick = { onPlace(p) },
                icon = { Icon(p.icon, null) },
                label = { Text(p.label, textAlign = TextAlign.Center, maxLines = 2) },
                modifier = Modifier.padding(vertical = 6.dp),
            )
        }
        Spacer(Modifier.weight(1f))
    }
}

@Composable
private fun PlaceBar(place: Place, onPlace: (Place) -> Unit) {
    NavigationBar(containerColor = MaterialTheme.colorScheme.surfaceContainerLow) {
        Place.entries.forEach { p ->
            NavigationBarItem(
                selected = p == place,
                onClick = { onPlace(p) },
                icon = { Icon(p.icon, null) },
                label = { Text(p.label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
            )
        }
    }
}

/** What every top-level header ends with: the piano's state and the settings. */
@Composable
fun HeaderActions(connection: ConnectionState, onPiano: () -> Unit, onSettings: () -> Unit) {
    PianoButton(connection, onPiano)
    IconButton(onClick = onSettings) { Icon(Icons.Rounded.Settings, "Cài đặt") }
}
