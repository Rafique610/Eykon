package com.eykon.memory

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.core.content.ContextCompat
import com.eykon.memory.capture.AudioCaptureService
import com.eykon.memory.retrieval.AskService
import com.eykon.memory.retrieval.QuestionSpeech
import com.eykon.memory.ui.navigation.AppNavigation
import com.eykon.memory.ui.theme.EykonMemoryTheme
import com.eykon.memory.ui.viewmodels.AddMemoryViewModel
import com.eykon.memory.ui.viewmodels.AskQuestionViewModel
import com.eykon.memory.ui.viewmodels.QuestionRecorder
import com.eykon.memory.ui.viewmodels.VideoViewModel
import com.eykon.memory.video.VideoCapture
import com.eykon.memory.video.VideoRepository
import java.io.File

class MainActivity : ComponentActivity() {

    private val addMemoryViewModel: AddMemoryViewModel by viewModels {
        val app = application as MemoryApp
        AddMemoryViewModel.provideFactory(app.database.memoryDao(), recorder("note.wav")) { file -> QuestionSpeech.transcribe(app, file, tag = "EykonNote") }
    }

    private val askQuestionViewModel: AskQuestionViewModel by viewModels {
        val app = application as MemoryApp
        val dao = app.database.memoryDao()
        val askService = AskService(dao) { app.database.openHelper.writableDatabase }
        AskQuestionViewModel.provideFactory(dao, askService::ask, recorder("question.wav")) { file -> QuestionSpeech.transcribe(app, file) }
    }

    /** EYKO-179: speech is recorded into the cache and written down on the phone (no Google recogniser, works offline). */
    private fun recorder(name: String): QuestionRecorder {
        val capture = AudioCaptureService()
        val wav = File(cacheDir, name)
        return object : QuestionRecorder {
            override fun start() = capture.startRecording(wav)
            override suspend fun stop() = capture.stopRecording()
            override fun cancel() = capture.cancelRecording()
        }
    }

    private val videoViewModel: VideoViewModel by viewModels {
        val app = application as MemoryApp
        val repository = VideoRepository { app.database.openHelper.writableDatabase }
        VideoViewModel.provideFactory(
            VideoCapture(applicationContext, repository, app.videoJobs), repository, app::kickVideoWorker,
            app.videoJobs::retry,
        )
    }

    /** EYKO-44: Android 13+ asks before an app may show the "processing video" notification. Without it the job still runs, just unseen. */
    private val notificationPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        enableEdgeToEdge()
        setContent {
            EykonMemoryTheme {
                AppNavigation(
                    addMemoryViewModel = addMemoryViewModel,
                    askQuestionViewModel = askQuestionViewModel,
                    videoViewModel = videoViewModel
                )
            }
        }
    }

    /**
     * EYKO-122: opening the app resets Android 15's 6 h a day for foreground services, so a queue the limit stopped is started
     * again here (a process that stayed alive does not pass MemoryApp.onCreate). With nothing queued the run ends at once.
     */
    override fun onStart() {
        super.onStart()
        (application as MemoryApp).kickVideoWorker()
    }
}
