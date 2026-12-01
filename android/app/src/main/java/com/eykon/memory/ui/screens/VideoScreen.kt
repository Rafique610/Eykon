package com.eykon.memory.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import android.graphics.BitmapFactory
import androidx.core.content.ContextCompat
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.eykon.memory.ui.viewmodels.FrameSheetState
import com.eykon.memory.ui.viewmodels.VideoViewModel
import com.eykon.memory.video.FrameHit
import com.eykon.memory.video.MakerSettings
import com.eykon.memory.video.PLACE_PERMISSIONS
import com.eykon.memory.video.SavedVideo
import com.eykon.memory.video.VideoFrame
import com.eykon.memory.video.VideoFrames
import com.eykon.memory.video.VideoPipeline
import com.eykon.memory.video.VideoWithJob
import com.eykon.memory.video.frameTime
import java.io.File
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

    Box(modifier = modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(16.dp),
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
                Text("Find a moment", style = MaterialTheme.typography.titleMedium)
                OutlinedTextField(
                    value = uiState.query,
                    onValueChange = viewModel::onQueryChanged,
                    label = { Text("What to look for, for example: a helmet") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { viewModel.onSearch() }),
                    modifier = Modifier.fillMaxWidth(),
                )
                Button(
                    onClick = viewModel::onSearch,
                    enabled = uiState.query.isNotBlank() && !uiState.isSearching,
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                ) {
                    Text(if (uiState.isSearching) "Searching…" else "Search frames")
                }
            }
            uiState.searchError?.let { message ->
                item { MessageCard(message, MaterialTheme.colorScheme.errorContainer) }
            }
            uiState.hits?.let { hits ->
                item {
                    Text(
                        if (hits.isEmpty()) "No frames are stored yet. Add a video and wait for it to finish."
                        else "Closest ${hits.size} frames for \"${uiState.searchedFor}\" (${uiState.searchMs} ms), best first",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
                items(hits, key = { "hit-${it.frameId}" }) { hit -> HitRow(hit) }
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
                VideoRow(
                    item,
                    onRetry = viewModel::onRetry,
                    onOpenFrames = {
                        viewModel.onFramesOpen(item.video.videoId, item.video.filePath, item.video.durationS)
                    },
                )
            }
        }
        uiState.frameSheet?.let { sheet ->
            FrameSheet(sheet, onDismiss = viewModel::onFramesClose)
        }
    }
}

@Composable
private fun MessageCard(text: String, color: androidx.compose.ui.graphics.Color) {
    Card(colors = CardDefaults.cardColors(containerColor = color), modifier = Modifier.fillMaxWidth()) {
        Text(text, modifier = Modifier.padding(12.dp))
    }
}

/** One found frame: the picture, when it was, how alike it is to the phrase, and its stored caption. */
@Composable
private fun HitRow(hit: FrameHit) {
    val picture = remember(hit.file) { BitmapFactory.decodeFile(hit.file.absolutePath)?.asImageBitmap() }
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(12.dp)) {
            if (picture != null) {
                Image(picture, contentDescription = hit.caption ?: "Video frame", contentScale = ContentScale.Fit, modifier = Modifier.fillMaxWidth().height(220.dp))
            }
            Text(
                String.format(Locale.ENGLISH, "%s · %.1f–%.1f s (best at %.1f s) · likeness %.3f", localTime(hit.recordedAt), hit.startS, hit.endS, hit.tS, hit.score),
                fontWeight = FontWeight.SemiBold,
            )
            hit.caption?.let { Text("Stored caption: $it", style = MaterialTheme.typography.bodySmall) }
        }
    }
}

/** The per-video detail sheet: counts, timeline, every kept frame and the dropped frames by reason. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FrameSheet(sheet: FrameSheetState, onDismiss: () -> Unit) {
    val error = sheet.error
    ModalBottomSheet(onDismissRequest = onDismiss) {
        when {
            sheet.isLoading -> Box(
                modifier = Modifier.fillMaxWidth().padding(32.dp),
                contentAlignment = Alignment.Center,
            ) { CircularProgressIndicator() }
            error != null -> Box(modifier = Modifier.padding(16.dp)) {
                MessageCard(error, MaterialTheme.colorScheme.errorContainer)
            }
            sheet.frames != null -> FrameSheetContent(sheet)
            else -> Unit
        }
    }
}

@Composable
private fun FrameSheetContent(sheet: FrameSheetState) {
    val data = sheet.frames ?: return
    val videosDir = remember(sheet.videoFilePath) { File(sheet.videoFilePath).parentFile?.parentFile }
    val kept = remember(data.frames) { data.frames.filter { it.kept } }
    val dropped = remember(data.frames) { data.frames.filterNot { it.kept } }
    val reasons = remember(dropped) {
        dropped.groupBy { reasonGroup(it.dropReason) }.entries.sortedByDescending { it.value.size }
    }
    var openReason by remember { mutableStateOf<String?>(null) }

    LazyColumn(
        modifier = Modifier.fillMaxWidth().fillMaxHeight(0.9f),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Text("${data.decoded} decoded, ${data.kept} kept", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        }
        item { FrameTimeline(data.frames, sheet.durationS) }
        item { Text("Kept frames (${kept.size})", style = MaterialTheme.typography.titleMedium) }
        if (kept.isEmpty()) {
            item { Text("No frames were kept.", style = MaterialTheme.typography.bodyMedium) }
        }
        items(kept, key = { "kept-${it.frameId}" }) { frame -> KeptFrameRow(frame, videosDir) }
        item { Text("Dropped frames (${dropped.size})", style = MaterialTheme.typography.titleMedium) }
        if (dropped.isEmpty()) {
            item { Text("No frames were dropped.", style = MaterialTheme.typography.bodyMedium) }
        }
        items(reasons, key = { "reason-${it.key}" }) { entry ->
            DropReasonRow(
                reason = entry.key,
                frames = entry.value,
                open = openReason == entry.key,
                onToggle = { openReason = if (openReason == entry.key) null else entry.key },
            )
        }
    }
}

/** Kept ticks in the primary colour, dropped ticks grey, over the video's full length. */
@Composable
private fun FrameTimeline(frames: List<VideoFrame>, durationS: Double) {
    val span = (if (durationS > 0) durationS else frames.maxOfOrNull { it.tS } ?: 1.0).coerceAtLeast(0.1)
    val keptFrames = remember(frames) { frames.filter { it.kept } }
    val droppedFrames = remember(frames) { frames.filterNot { it.kept } }
    val background = MaterialTheme.colorScheme.surfaceVariant
    val keptColor = MaterialTheme.colorScheme.primary
    val droppedColor = MaterialTheme.colorScheme.outline
    Column {
        Canvas(modifier = Modifier.fillMaxWidth().height(18.dp)) {
            drawRect(background)
            droppedFrames.forEach { frame ->
                val x = (frame.tS / span).toFloat().coerceIn(0f, 1f) * size.width
                drawLine(droppedColor, Offset(x, 0f), Offset(x, size.height), strokeWidth = 3f)
            }
            keptFrames.forEach { frame ->
                val x = (frame.tS / span).toFloat().coerceIn(0f, 1f) * size.width
                drawLine(keptColor, Offset(x, 0f), Offset(x, size.height), strokeWidth = 3f)
            }
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("0:00", style = MaterialTheme.typography.bodySmall)
            Text(frameTime(span), style = MaterialTheme.typography.bodySmall)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Text("Kept", style = MaterialTheme.typography.bodySmall, color = keptColor)
            Text("Dropped", style = MaterialTheme.typography.bodySmall, color = droppedColor)
        }
    }
}

@Composable
private fun KeptFrameRow(frame: VideoFrame, videosDir: File?) {
    val file = remember(frame.path, videosDir) { videosDir?.let { File(it, frame.path) } }
    val picture = remember(file) {
        file?.takeIf { it.exists() }?.let { BitmapFactory.decodeFile(it.absolutePath)?.asImageBitmap() }
    }
    Card(modifier = Modifier.fillMaxWidth()) {
        Row(modifier = Modifier.padding(12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            if (picture != null) {
                Image(
                    picture,
                    contentDescription = frame.caption ?: "Frame at ${frameTime(frame.tS)}",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.size(96.dp),
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(frameTime(frame.tS), fontWeight = FontWeight.SemiBold)
                Text(frame.caption ?: "No caption yet", style = MaterialTheme.typography.bodyMedium)
                Text("Action: ${frame.action ?: "not named"}", style = MaterialTheme.typography.bodySmall)
                Text("Place: ${frame.place ?: "not named"}", style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

@Composable
private fun DropReasonRow(reason: String, frames: List<VideoFrame>, open: Boolean, onToggle: () -> Unit) {
    Card(modifier = Modifier.fillMaxWidth().clickable(onClick = onToggle)) {
        Column(modifier = Modifier.padding(12.dp)) {
            Text("$reason (${frames.size})", fontWeight = FontWeight.SemiBold)
            if (open) {
                Text(
                    frames.sortedBy { it.tS }.joinToString(" · ") { frameTime(it.tS) },
                    style = MaterialTheme.typography.bodySmall,
                )
            } else {
                Text("Tap for the seconds", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
            }
        }
    }
}

/** Duplicate reasons carry the frame they duplicate; group them all under "duplicate". */
private fun reasonGroup(reason: String?): String = when {
    reason == null -> "dropped"
    reason.startsWith("duplicate") -> "duplicate"
    else -> reason
}

@Composable
private fun VideoRow(item: VideoWithJob, onRetry: (Long) -> Unit, onOpenFrames: () -> Unit) {
    Card(modifier = Modifier.fillMaxWidth().clickable(onClick = onOpenFrames)) {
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
            Text("Tap for every frame", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
            if (item.jobStatus == "failed" && item.jobId != null) {
                Button(onClick = { onRetry(item.jobId) }, modifier = Modifier.padding(top = 8.dp)) { Text("Retry") }
            }
        }
    }
}

private val VIDEO_TYPES = arrayOf("video/*")
