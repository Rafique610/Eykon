package com.eykon.memory.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.core.content.ContextCompat
import com.eykon.memory.retrieval.AskAnswer
import com.eykon.memory.retrieval.Kind
import com.eykon.memory.retrieval.Proof
import com.eykon.memory.ui.components.MemoryHeaderBar
import com.eykon.memory.ui.viewmodels.AskQuestionViewModel
import com.eykon.memory.ui.viewmodels.Voice
import java.io.File

/** The one Ask screen (EYKO-151): one question searches notes and videos; one answer, then the proofs behind it. */
@Composable
fun AskQuestionScreen(viewModel: AskQuestionViewModel, modifier: Modifier = Modifier) {
    val state by viewModel.uiState.collectAsState()
    var opened by remember { mutableStateOf<Proof?>(null) }

    Column(modifier = modifier.fillMaxSize()) {
        MemoryHeaderBar(memoryCount = state.memoryCount, isModelReady = true)
        LazyColumn(modifier = Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
                    Column(Modifier.padding(16.dp)) {
                        Text("Ask", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Text("Searches your notes and your videos: what was seen, and what was said.",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(Modifier.height(12.dp))
                        OutlinedTextField(
                            value = state.query, onValueChange = viewModel::onQueryChanged, modifier = Modifier.fillMaxWidth(),
                            label = { Text("For example: where are my keys?") }, enabled = !state.isLoading, maxLines = 3,
                        )
                        Spacer(Modifier.height(12.dp))
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            SpeakButton(state.voice, enabled = !state.isLoading, onTap = viewModel::onVoiceTapped,
                                onDenied = { viewModel.onSpeechError("Eykon needs the microphone to hear a question. Type it instead.") },
                                modifier = Modifier.weight(1f))
                            Button(onClick = { viewModel.askQuestion() }, modifier = Modifier.weight(1f),
                                enabled = !state.isLoading && state.voice == Voice.IDLE && state.query.isNotBlank()) {
                                Text("Ask")
                            }
                        }
                    }
                }
            }
            if (state.voice == Voice.LISTENING) item {
                Text("Listening… say your question, then tap Stop.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
            }
            if (state.isLoading) item {
                Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.5.dp)
                    Spacer(Modifier.width(12.dp))
                    Text("Searching notes and videos…", style = MaterialTheme.typography.bodyMedium)
                }
            }
            state.errorMessage?.let { msg -> item { Text(msg, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium) } }
            val answer = state.answer
            if (answer != null && !state.isLoading) {
                item {
                    Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp), colors = CardDefaults.cardColors(
                        containerColor = if (answer.found) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant)) {
                        Column(Modifier.padding(16.dp)) {
                            Text("“${state.askedFor}”", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Spacer(Modifier.height(6.dp))
                            Text(answer.text, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
                            Spacer(Modifier.height(6.dp))
                            Text(if (answer.found) "${answer.proofs.size} proof${if (answer.proofs.size == 1) "" else "s"} below · ${answer.ms} ms"
                                else "Nothing in your notes or videos matched well enough · ${answer.ms} ms",
                                style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
                items(answer.proofs, key = { it.key }) { proof -> ProofCard(proof, onOpen = { opened = proof }) }
            }
        }
    }
    opened?.let { proof -> FrameDialog(proof) { opened = null } }
}

/** EYKO-179: Speak → Stop → Understanding…; the question is written down on the phone, no network. */
@Composable
private fun SpeakButton(voice: Voice, enabled: Boolean, onTap: () -> Unit, onDenied: () -> Unit, modifier: Modifier) {
    val context = LocalContext.current
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted -> if (granted) onTap() else onDenied() }
    Button(
        onClick = {
            if (voice != Voice.IDLE || ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) onTap()
            else permission.launch(Manifest.permission.RECORD_AUDIO)
        },
        modifier = modifier,
        enabled = enabled && voice != Voice.UNDERSTANDING,
        colors = ButtonDefaults.buttonColors(
            containerColor = if (voice == Voice.LISTENING) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primaryContainer,
            contentColor = if (voice == Voice.LISTENING) MaterialTheme.colorScheme.onError else MaterialTheme.colorScheme.onPrimaryContainer,
        ),
    ) {
        when (voice) {
            Voice.IDLE -> Text("🎤  Speak")
            Voice.LISTENING -> Text("■  Stop")
            Voice.UNDERSTANDING -> {
                CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                Spacer(Modifier.width(8.dp))
                Text("Understanding…")
            }
        }
    }
}

@Composable
private fun ProofCard(proof: Proof, onOpen: () -> Unit) {
    val video = proof.kind == Kind.VIDEO
    Card(Modifier.fillMaxWidth().then(if (video && proof.framePath != null) Modifier.clickable(onClick = onOpen) else Modifier), shape = RoundedCornerShape(12.dp)) {
        Row(Modifier.padding(12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            if (video) FrameImage(proof.framePath, Modifier.size(width = 112.dp, height = 84.dp), sampleSize = 4)
            Column(Modifier.weight(1f)) {
                Text(
                    if (video) "Video · ${proof.whenText}${proof.atS?.let { " · at ${AskAnswer.seconds(it)}" }.orEmpty()}" else "Note · ${proof.whenText}",
                    style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold,
                )
                proof.text?.takeIf { it.isNotBlank() }?.let { Text(it, style = MaterialTheme.typography.bodyMedium, maxLines = 4) }
                proof.quote?.takeIf { it.isNotBlank() }?.let {
                    Text("Said: “$it”", style = MaterialTheme.typography.bodySmall, fontStyle = FontStyle.Italic, maxLines = 4)
                }
            }
        }
    }
}

@Composable
private fun FrameImage(path: String?, modifier: Modifier, sampleSize: Int) {
    val bitmap = remember(path, sampleSize) {
        path?.takeIf { File(it).exists() }?.let { BitmapFactory.decodeFile(it, BitmapFactory.Options().apply { inSampleSize = sampleSize }) }
    }
    if (bitmap != null) Image(bitmap.asImageBitmap(), contentDescription = "Frame from the video", modifier = modifier, contentScale = ContentScale.Crop)
    else Card(modifier, colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {}
}

/** The proof's frame at full size, with when it was. */
@Composable
private fun FrameDialog(proof: Proof, onClose: () -> Unit) = Dialog(onDismissRequest = onClose) {
    Card(shape = RoundedCornerShape(16.dp)) {
        Column(Modifier.padding(12.dp)) {
            FrameImage(proof.framePath, Modifier.fillMaxWidth().height(260.dp), sampleSize = 1)
            Spacer(Modifier.height(8.dp))
            Text("${proof.whenText}${proof.atS?.let { " · at ${AskAnswer.seconds(it)} into the video" }.orEmpty()}", style = MaterialTheme.typography.labelLarge)
            proof.text?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
            TextButton(onClick = onClose, modifier = Modifier.align(Alignment.End)) { Text("Close") }
        }
    }
}
