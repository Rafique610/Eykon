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
        val dao = (application as MemoryApp).database.memoryDao()
        AddMemoryViewModel.provideFactory(dao, applicationContext)
    }

    private val askQuestionViewModel: AskQuestionViewModel by viewModels {
        val app = application as MemoryApp
        val dao = app.database.memoryDao()
        val askService = AskService(dao) { app.database.openHelper.writableDatabase }
        // EYKO-179: a spoken question is recorded here and written down on the phone (no Google recogniser, works offline)
        val capture = AudioCaptureService()
        val wav = File(cacheDir, "question.wav")
        val recorder = object : QuestionRecorder {
            override fun start() = capture.startRecording(wav)
            override suspend fun stop() = capture.stopRecording()
            override fun cancel() = capture.cancelRecording()
        }
        AskQuestionViewModel.provideFactory(dao, askService::ask, recorder) { file -> QuestionSpeech.transcribe(app, file) }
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
