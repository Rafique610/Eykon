package com.eykon.memory.ui.components

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.eykon.memory.ui.viewmodels.Voice

/** EYKO-179: Speak → Stop → Understanding…; what was said is written down on the phone, no network. Ask and Capture tabs. */
@Composable
fun SpeakButton(voice: Voice, enabled: Boolean, onTap: () -> Unit, onDenied: () -> Unit, modifier: Modifier = Modifier) {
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
