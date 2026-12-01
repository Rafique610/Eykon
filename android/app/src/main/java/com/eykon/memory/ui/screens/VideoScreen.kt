package com.eykon.memory.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.core.content.ContextCompat
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.eykon.memory.ui.viewmodels.VideoViewModel
import com.eykon.memory.video.MakerSettings
import com.eykon.memory.video.PLACE_PERMISSIONS
import com.eykon.memory.video.SavedVideo
import com.eykon.memory.video.VideoPipeline
import com.eykon.memory.video.VideoWithJob
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val WHEN = DateTimeFormatter.ofPattern("d MMM yyyy, HH:mm", Locale.ENGLISH)

private fun localTime(isoUtc: String): String =
    WHEN.format(Instant.parse(isoUtc).atZone(ZoneId.systemDefault()))

/** Where the video's job stands, in plain words, from the stored job row. */
private fun statusLabel(item: VideoWithJob): String {
    val stages = VideoPipeline.STAGES.map { it.first }
    val done = stages.indexOf(item.jobStage) + 1 // 0 when no stage has finished
    return when (item.jobStatus) {
        null -> "Saved, no job (added before the queue existed)"
        "queued" -> if (item.jobAttempts > 0) "Waiting to retry (attempt ${item.jobAttempts + 1})" else "Waiting in the queue"
        "running" -> "Processing: stage ${done + 1} of ${stages.size}"
        "failed" -> "Failed at stage ${done + 1} of ${stages.size} (${stages.getOrElse(done) { "?" }}) after ${item.jobAttempts} attempts: ${item.jobError.orEmpty()}"
        "done" -> when {
            item.video.status == "ready" -> "Ready to search"
            stages.isEmpty() -> "Job finished (no processing stages exist yet)"
            else -> "Job finished ($done of ${stages.size} stages)"
        }
        else -> item.jobStatus
    }
}

private fun count(n: Int, thing: String) = if (n == 1) "1 $thing" else "$n ${thing}s"

private fun confirmation(saved: SavedVideo): String {
    val video = saved.video
    val time = if (saved.timeFromFile) {
        "Recorded ${localTime(video.recordedAt)}"
    } else {
        "Added ${localTime(video.recordedAt)} (the file carries no recording time)"
    }
    val place = if (video.lat != null && video.lon != null) {
        String.format(Locale.ENGLISH, ", at %.4f, %.4f", video.lat, video.lon)
    } else ""
    return String.format(Locale.ENGLISH, "Saved. %s, %.0f s%s.", time, video.durationS, place)
}

@Composable
fun VideoScreen(
    viewModel: VideoViewModel,
    modifier: Modifier = Modifier,
) {
    val uiState by viewModel.uiState.collectAsState()
    // EYKO-127: the system file picker, not the photo picker: the photo picker removes where a video was recorded and offers no
    // way to keep it. Its links can still be kept across restarts (EYKO-126) and give the file's real name.
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        viewModel.onVideoPicked(uri)
    }
    // Android hides a video's recording place unless the app may read media locations AND open the original file (full video
    // access); both are asked for together, and adding works without them (the place is then not kept and the screen says so).
    val context = LocalContext.current
    val askPlace = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { picker.launch(VIDEO_TYPES) }
    val addVideo = {
        if (PLACE_PERMISSIONS.all { ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED }) {
            picker.launch(VIDEO_TYPES)
        } else {
            askPlace.launch(PLACE_PERMISSIONS)
        }
    }

    // EYKO-122: on makers that stop background work, say which setting keeps it going; gone once battery use is unrestricted
    // (Xiaomi's autostart cannot be read by an app, so it is only in the text).
    val makerHint = MakerSettings.hint(Build.MANUFACTURER)?.takeUnless {
        (context.getSystemService(android.content.Context.POWER_SERVICE) as PowerManager).isIgnoringBatteryOptimizations(context.packageName)
    }

    LazyColumn(
        modifier = modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Text("Video memory", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            Text(
                "Add a recorded clip. It is stored on this phone and nothing is sent anywhere.",
                style = MaterialTheme.typography.bodyMedium,
            )
        }
        item {
            Button(
                onClick = addVideo,
                enabled = !uiState.isSaving,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(if (uiState.isSaving) "Saving…" else "Add a video")
            }
        }
        if (uiState.isSaving) {
            item { CircularProgressIndicator() }
        }
        if (makerHint != null) item {
            Column {
                MessageCard(makerHint, MaterialTheme.colorScheme.secondaryContainer)
                TextButton(onClick = {
                    context.startActivity(
                        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null)),
                    )
                }) { Text("Open Eykon's settings") }
            }
        }
        uiState.readyNotice?.let { notice ->
            item { MessageCard(notice, MaterialTheme.colorScheme.primaryContainer) }
        }
        uiState.saved?.let { saved ->
            item {
                MessageCard(confirmation(saved), MaterialTheme.colorScheme.primaryContainer)
            }
            // Android stops asking after the permission is refused twice, and the media-location switch only appears once
            // "Photos and videos" allows some access (checked on the Pixel, Android 17), so the note gives that path
            if (saved.placeBlocked) item {
                Column {
                    MessageCard(
                        "Where this video was recorded was not kept: Eykon may not read media locations. " +
                            "To keep it: Settings, Permissions, Photos and videos, \"Always allow all\", " +
                            "then turn on media location.",
                        MaterialTheme.colorScheme.secondaryContainer,
                    )
                    TextButton(onClick = {
                        context.startActivity(
                            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null)),
                        )
                    }) { Text("Allow it in Settings") }
                }
            }
        }
        uiState.errorMessage?.let { message ->
            item {
                MessageCard(message, MaterialTheme.colorScheme.errorContainer)
            }
        }
        item {
            // EYKO-151: searching moved to the Ask tab, which searches videos and notes together and answers with proof.
            Text("To find a moment, ask on the Ask tab: it searches what was seen and what was said.",
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        item {
            Text(
                when {
                    uiState.videos.isEmpty() -> "No videos yet."
                    uiState.totalVideos > uiState.videos.size -> "Saved videos (${uiState.totalVideos}), newest ${uiState.videos.size} shown"
                    else -> "Saved videos (${uiState.totalVideos})"
                },
                style = MaterialTheme.typography.titleMedium,
            )
        }
        items(uiState.videos, key = { it.video.videoId }) { item ->
            VideoRow(item, onRetry = viewModel::onRetry)
        }
    }
}

@Composable
private fun MessageCard(text: String, color: androidx.compose.ui.graphics.Color) {
    Card(colors = CardDefaults.cardColors(containerColor = color), modifier = Modifier.fillMaxWidth()) {
        Text(text, modifier = Modifier.padding(12.dp))
    }
}

@Composable
private fun VideoRow(item: VideoWithJob, onRetry: (Long) -> Unit) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(12.dp)) {
            Text(localTime(item.video.recordedAt), fontWeight = FontWeight.SemiBold)
            Text(
                String.format(Locale.ENGLISH, "%.0f s · %s", item.video.durationS, statusLabel(item)),
                style = MaterialTheme.typography.bodySmall,
            )
            Text(
                "${count(item.keptFrames, "frame")} kept · ${count(item.speechSegments, "speech segment")} · ${count(item.transcriptChunks, "transcript chunk")}",
                style = MaterialTheme.typography.bodySmall,
            )
            if (item.jobStatus == "failed" && item.jobId != null) {
                Button(onClick = { onRetry(item.jobId) }, modifier = Modifier.padding(top = 8.dp)) { Text("Retry") }
            }
        }
    }
}

private val VIDEO_TYPES = arrayOf("video/*")
