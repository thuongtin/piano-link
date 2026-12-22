package com.alittlewin.pianolink.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** Size of the app window in dp, and the layout decisions every screen shares. */
@Immutable
data class WindowSize(val width: Dp, val height: Dp, private val fontScale: Float = 1f) {
    /** Room for the navigation rail and two panes. */
    val twoPane: Boolean get() = width >= 840.dp
    val roomy: Boolean get() = width >= 600.dp

    /** A title, a labelled switch and five actions fit one row. Large text needs more width for the same words. */
    val wideHeader: Boolean get() = width / fontScale >= 700.dp
    /** Landscape on a small tablet or phone: height is what runs out first. */
    val short: Boolean get() = width > height && height < 780.dp
    val margin: Dp get() = if (roomy) 24.dp else 16.dp
}

@Composable
fun windowSize(): WindowSize {
    val px = LocalWindowInfo.current.containerSize
    return with(LocalDensity.current) { WindowSize(px.width.toDp(), px.height.toDp(), fontScale) }
}

/** The one-row header: Back (when there is one), title and actions share the row. */
@Composable
fun ScreenHeader(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    onBack: (() -> Unit)? = null,
    backLabel: String = "Quay lại",
    actions: @Composable RowScope.() -> Unit = {},
) {
    val margin = windowSize().margin
    Row(
        modifier.fillMaxWidth().statusBarsPadding().heightIn(min = 64.dp)
            .padding(start = if (onBack != null) 4.dp else margin, end = margin - 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (onBack != null) IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, backLabel) }
        Column(Modifier.weight(1f).padding(end = 8.dp)) {
            Text(title, style = MaterialTheme.typography.headlineMedium, maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.semantics { heading() })
            if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        actions()
    }
}

@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier, action: @Composable RowScope.() -> Unit = {}) {
    Row(modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(text, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f).semantics { heading() })
        action()
    }
}

/** A value with minus and plus beside it: the quickest way to nudge a tempo while sitting at the piano. */
@Composable
fun Stepper(
    text: String,
    name: String,
    onMinus: () -> Unit,
    onPlus: () -> Unit,
    modifier: Modifier = Modifier,
    canMinus: Boolean = true,
    canPlus: Boolean = true,
    valueWidth: Dp = 56.dp,
    onValue: (() -> Unit)? = null,
) {
    val colors = MaterialTheme.colorScheme
    Surface(modifier.height(48.dp), shape = CircleShape, color = colors.surfaceContainerHighest) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onMinus, enabled = canMinus) { Icon(Icons.Rounded.Remove, "Giảm $name") }
            val label = @Composable {
                Box(Modifier.widthIn(min = valueWidth).height(48.dp), contentAlignment = Alignment.Center) {
                    Text(text, style = MaterialTheme.typography.titleSmall, maxLines = 1, textAlign = TextAlign.Center)
                }
            }
            if (onValue != null) Surface(onClick = onValue, color = colors.surfaceContainerHighest,
                modifier = Modifier.semantics { contentDescription = "$name $text, mở tùy chỉnh"; role = Role.Button }) { label() }
            else label()
            IconButton(onClick = onPlus, enabled = canPlus) { Icon(Icons.Rounded.Add, "Tăng $name") }
        }
    }
}

@Composable
fun EmptyState(
    icon: ImageVector,
    title: String,
    detail: String? = null,
    modifier: Modifier = Modifier,
    action: (@Composable () -> Unit)? = null,
) {
    val colors = MaterialTheme.colorScheme
    Column(modifier.fillMaxWidth().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Icon(icon, null, Modifier.size(36.dp), tint = colors.outline)
        Text(title, style = MaterialTheme.typography.titleSmall, textAlign = TextAlign.Center)
        if (detail != null) Text(detail, style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant,
            textAlign = TextAlign.Center, modifier = Modifier.widthIn(max = 420.dp))
        if (action != null) { Spacer(Modifier.height(4.dp)); action() }
    }
}

/** A problem, with the way out of it when there is one. */
@Composable
fun ErrorCard(text: String, modifier: Modifier = Modifier, action: (@Composable () -> Unit)? = null) {
    Surface(modifier.fillMaxWidth(), shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.errorContainer) {
        Row(Modifier.padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(text, Modifier.weight(1f).padding(vertical = 6.dp), color = MaterialTheme.colorScheme.onErrorContainer,
                style = MaterialTheme.typography.bodyMedium)
            action?.invoke()
        }
    }
}

@Composable
fun Tag(text: String, strong: Boolean = false) {
    val colors = MaterialTheme.colorScheme
    Surface(shape = RoundedCornerShape(6.dp), color = if (strong) colors.primaryContainer else colors.surfaceContainerHighest) {
        Text(text, Modifier.padding(horizontal = 7.dp, vertical = 2.dp), style = MaterialTheme.typography.labelSmall, maxLines = 1,
            color = if (strong) colors.onPrimaryContainer else colors.onSurfaceVariant)
    }
}

@Composable
fun FavoriteButton(favorite: Boolean, name: String?, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val what = if (name == null) "" else " $name"
    IconButton(onClick = onClick, modifier = modifier) {
        Icon(if (favorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
            if (favorite) "Bỏ yêu thích$what" else "Yêu thích$what",
            tint = if (favorite) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** The whole row toggles, so the target is as wide as the sheet. */
@Composable
fun SwitchRow(title: String, detail: String?, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().toggleable(checked, role = Role.Switch, onValueChange = onChange).heightIn(min = 56.dp).padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f).padding(end = 16.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            if (detail != null) Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = null)
    }
}

@Composable
fun SettingLabel(text: String, modifier: Modifier = Modifier) {
    Text(text, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, modifier = modifier.padding(top = 16.dp))
}

/** Rounded panel that groups related settings or facts. */
@Composable
fun Panel(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Surface(modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainer) {
        Column(Modifier.padding(horizontal = 20.dp, vertical = 14.dp)) { content() }
    }
}
