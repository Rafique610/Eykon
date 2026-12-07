package com.eykon.memory.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.eykon.memory.video.LastSeen

/** Rows shown before "Show all". */
private const val SHORT_LIST = 5

/** EYKO-135: where each object was last seen, above the saved videos. Tapping a row opens its frame. */
internal fun LazyListScope.lastSeenSection(rows: List<LastSeen>, all: Boolean, onToggle: () -> Unit, onOpen: (LastSeen) -> Unit) {
    item { Text("Last seen", style = MaterialTheme.typography.titleMedium) }
    if (rows.isEmpty()) {
        item { Text("Nothing seen yet", style = MaterialTheme.typography.bodyMedium) }
        return
    }
    items(if (all) rows else rows.take(SHORT_LIST), key = { "seen-${it.sightingId}" }) { seen ->
        Card(modifier = Modifier.fillMaxWidth().clickable { onOpen(seen) }) {
            Row(modifier = Modifier.padding(12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                // the whole frame: a crop to fill can cut off the very object the row is about
                FrameImage(seen.framePath, Modifier.size(width = 128.dp, height = 72.dp), sampleSize = 4, scale = ContentScale.Fit)
                Column(modifier = Modifier.weight(1f)) {
                    Text(seen.label.replaceFirstChar { it.uppercase() }, fontWeight = FontWeight.SemiBold)
                    Text(localTime(seen.seenAt), style = MaterialTheme.typography.bodySmall)
                    seen.place?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
                }
            }
        }
    }
    if (rows.size > SHORT_LIST) {
        item { TextButton(onClick = onToggle) { Text(if (all) "Show fewer" else "Show all ${rows.size}") } }
    }
}
