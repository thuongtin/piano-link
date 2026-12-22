package com.alittlewin.pianolink.ui

import androidx.compose.foundation.layout.size
import com.alittlewin.pianolink.library.Piece
import kotlinx.coroutines.flow.drop

fun formatDuration(ms: Long): String {
    val total = (ms + 500) / 1000
    return if (total >= 3600) "%d:%02d:%02d".format(total / 3600, total / 60 % 60, total % 60)
    else "%d:%02d".format(total / 60, total % 60)
}

fun formatClock(us: Long): String = formatDuration(us / 1000)

/** Vietnamese key label: "G major" -> "Sol trưởng (G)". */
fun keyVietnamese(key: String?, estimated: Boolean = false): String? {
    if (key == null) return null
    val parts = key.split(' ')
    if (parts.size != 2) return key
    val letter = parts[0]
    val name = when (letter[0]) { 'C' -> "Đô"; 'D' -> "Rê"; 'E' -> "Mi"; 'F' -> "Fa"; 'G' -> "Sol"; 'A' -> "La"; 'B' -> "Si"; else -> letter }
    val accidental = letter.drop(1).replace("♯", " thăng").replace("♭", " giáng")
    val mode = if (parts[1] == "minor") "thứ" else "trưởng"
    return "$name$accidental $mode ($letter)" + if (estimated) " · ước tính" else ""
}

fun Piece.subtitle(): String =
    if (work != null) listOfNotNull(work.takeIf { it != title }, arranger?.let { "bản soạn: $it" }).joinToString(" · ")
    else listOfNotNull(movement, catalogNo).joinToString(" · ")

fun Piece.metaLine(): String = listOfNotNull(
    key?.let { k -> k.replace(" major", " trưởng").replace(" minor", " thứ") + if (keyEstimated) "*" else "" },
    meter,
    if (durationMs > 0) formatDuration(durationMs) else null,
).joinToString(" · ")
