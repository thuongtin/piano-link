package com.alittlewin.pianolink.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.alittlewin.pianolink.learn.Curriculum
import com.alittlewin.pianolink.learn.LessonEntry
import com.alittlewin.pianolink.library.Density
import com.alittlewin.pianolink.library.LibraryCollection
import com.alittlewin.pianolink.library.Mood
import com.alittlewin.pianolink.library.Piece

/** One piece in a list. The whole row opens it; the heart is the only other target. */
@Composable
fun PieceRow(
    piece: Piece,
    favorite: Boolean,
    current: Boolean,
    onClick: () -> Unit,
    onFavorite: () -> Unit,
    modifier: Modifier = Modifier,
    showComposer: Boolean = true,
) {
    val colors = MaterialTheme.colorScheme
    ListRow(current, onClick, modifier) {
        Column(Modifier.weight(1f).padding(vertical = 10.dp)) {
            Text(piece.title, style = MaterialTheme.typography.titleMedium.copy(fontSize = 17.sp), maxLines = 2, overflow = TextOverflow.Ellipsis)
            val second = listOfNotNull(piece.composerLine.takeIf { showComposer }, piece.subtitle().takeIf { it.isNotEmpty() }).joinToString(" · ")
            if (second.isNotEmpty()) Text(second, style = MaterialTheme.typography.bodyMedium, color = colors.onSurface.copy(alpha = 0.85f),
                maxLines = 1, overflow = TextOverflow.Ellipsis)
            Row(Modifier.padding(top = 2.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (!piece.hasSheet) Tag("Chỉ có MIDI")
                if (piece.collection != LibraryCollection.CLASSICAL) Tag(piece.collection.label)
                val facts = listOfNotNull(
                    piece.metaLine().takeIf { it.isNotEmpty() },
                    piece.density.takeIf { it != Density.UNKNOWN }?.let { "nốt ${it.label.lowercase()}" },
                    piece.moods.firstOrNull { it != Mood.FILM }?.label?.lowercase(),
                ).joinToString(" · ")
                Text(facts, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        FavoriteButton(favorite, piece.title, onFavorite)
    }
}

/** One lesson in a list, with its number (or a check once learnt) and its stars. */
@Composable
fun LessonRow(
    entry: LessonEntry,
    stars: Int,
    favorite: Boolean,
    onClick: () -> Unit,
    onFavorite: () -> Unit,
    modifier: Modifier = Modifier,
    current: Boolean = false,
    showStage: Boolean = true,
    note: String? = null,
) {
    val colors = MaterialTheme.colorScheme
    val lesson = entry.lesson
    val learnt = Curriculum.learnt(stars)
    ListRow(current, onClick, modifier) {
        Box(Modifier.size(36.dp).background(if (learnt) colors.primary else colors.surfaceContainerHighest, CircleShape),
            contentAlignment = Alignment.Center) {
            if (learnt) Icon(Icons.Rounded.Check, "Đã đạt", Modifier.size(20.dp), tint = colors.onPrimary)
            else Text("${entry.number}", style = MaterialTheme.typography.titleSmall, color = colors.onSurfaceVariant)
        }
        Column(Modifier.weight(1f).padding(start = 14.dp, end = 4.dp).padding(vertical = 10.dp)) {
            Text(lesson.title, style = MaterialTheme.typography.titleMedium.copy(fontSize = 17.sp), maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(
                if (showStage) "Chặng ${entry.stageIndex} · ${entry.stage.title}" else lesson.goal.ifBlank { lesson.metaLine() },
                style = MaterialTheme.typography.bodyMedium, color = colors.onSurface.copy(alpha = 0.85f),
                maxLines = if (showStage) 1 else 2, overflow = TextOverflow.Ellipsis,
            )
            Text(listOfNotNull(note, lesson.metaLine()).joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant,
                maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp))
        }
        if (stars > 0) Stars(stars, size = 16.dp)
        FavoriteButton(favorite, lesson.title, onFavorite)
    }
}

@Composable
private fun ListRow(current: Boolean, onClick: () -> Unit, modifier: Modifier, content: @Composable RowScope.() -> Unit) {
    val colors = MaterialTheme.colorScheme
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(14.dp),
        color = if (current) colors.secondaryContainer else Color.Transparent,
        contentColor = if (current) colors.onSecondaryContainer else colors.onSurface,
        modifier = modifier.fillMaxWidth().semantics { if (current) stateDescription = "Đang mở" },
    ) {
        Row(Modifier.heightIn(min = 72.dp).padding(start = 12.dp), verticalAlignment = Alignment.CenterVertically, content = content)
    }
}
