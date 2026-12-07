package com.eykon.memory.ui.viewmodels

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.eykon.memory.video.LastSeen
import com.eykon.memory.video.SavedVideo
import com.eykon.memory.video.UploadException
import com.eykon.memory.video.VideoCapture
import com.eykon.memory.video.VideoFrames
import com.eykon.memory.video.VideoRepository
import com.eykon.memory.video.VideoWithJob
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** The video whose frame list is open, and what has been loaded for it. */
data class FrameSheetState(
    val videoId: String,
    val videoFilePath: String,
    val durationS: Double,
    val frames: VideoFrames? = null,
    val isLoading: Boolean = false,
    val error: String? = null,
)

data class VideoUiState(
    val isSaving: Boolean = false,
    val saved: SavedVideo? = null,
    val errorMessage: String? = null,
    val videos: List<VideoWithJob> = emptyList(),
    /** All saved videos; [videos] holds only the newest of them. */
    val totalVideos: Int = 0,
    /** The latest sighting of each object (EYKO-135). */
    val lastSeen: List<LastSeen> = emptyList(),
    /** The open per-video frame sheet, or null when it is closed. */
    val frameSheet: FrameSheetState? = null,
    /** "Your video from 7 Oct is ready to search.", shown once when a video finishes while the app is open. */
    val readyNotice: String? = null,
)

class VideoViewModel(
    private val capture: VideoCapture,
    private val repository: VideoRepository,
    private val startProcessing: () -> Unit,
    private val retryJob: (Long) -> Unit,
) : ViewModel() {

    private val _uiState = MutableStateFlow(VideoUiState())
    val uiState: StateFlow<VideoUiState> = _uiState.asStateFlow()

    private var watching: Job? = null

    /** The ready videos already seen, so each one is announced once. Null until the list has been loaded once. */
    private var knownReady: Set<String>? = null

    init {
        watchJobs()
    }

    fun onVideoPicked(uri: Uri?) {
        if (uri == null) return
        _uiState.update { it.copy(isSaving = true, saved = null, errorMessage = null) }
        viewModelScope.launch {
            try {
                val saved = withContext(Dispatchers.IO) { capture.save(uri) }
                _uiState.update { it.copy(isSaving = false, saved = saved) }
                startProcessing()
            } catch (e: UploadException) {
                _uiState.update { it.copy(isSaving = false, errorMessage = e.message) }
            } catch (e: Exception) {
                _uiState.update { it.copy(isSaving = false, errorMessage = "The video could not be saved (${e.javaClass.simpleName}).") }
            }
            watchJobs()
        }
    }

    /** Put a failed job back in the queue; it starts again at the stage that failed. */
    fun onRetry(jobId: Long) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { retryJob(jobId) }
            startProcessing()
            watchJobs()
        }
    }

    /** EYKO-66: delete a video the person has confirmed. */
    fun onDelete(videoId: String) {
        viewModelScope.launch {
            try {
                val sourceUri = withContext(Dispatchers.IO) { repository.get(videoId)?.sourceUri }
                if (withContext(Dispatchers.IO) { repository.delete(videoId) }) {
                    capture.releaseReadPermission(sourceUri) // EYKO-66 review: the gallery grant is given back too
                    _uiState.update { state ->
                        state.copy(
                            videos = state.videos.filterNot { it.video.videoId == videoId },
                            saved = state.saved?.takeUnless { it.video.videoId == videoId },
                            frameSheet = state.frameSheet?.takeUnless { it.videoId == videoId },
                            readyNotice = null,
                            errorMessage = null,
                        )
                    }
                } else {
                    _uiState.update { it.copy(errorMessage = "This video is being processed. Delete it when processing has finished.") }
                }
            } catch (e: Exception) {
                _uiState.update { it.copy(errorMessage = "The video could not be deleted (${e.javaClass.simpleName}).") }
            }
            watchJobs()
        }
    }

    /** Open one video's frame sheet and load every decoded frame it has. */
    fun onFramesOpen(videoId: String, videoFilePath: String, durationS: Double) {
        _uiState.update { it.copy(frameSheet = FrameSheetState(videoId, videoFilePath, durationS, isLoading = true)) }
        viewModelScope.launch {
            try {
                val frames = withContext(Dispatchers.IO) { repository.framesOf(videoId) }
                _uiState.update { state ->
                    if (state.frameSheet?.videoId == videoId) {
                        state.copy(frameSheet = state.frameSheet.copy(frames = frames, isLoading = false))
                    } else {
                        state
                    }
                }
            } catch (e: Exception) {
                _uiState.update { state ->
                    if (state.frameSheet?.videoId == videoId) {
                        state.copy(frameSheet = state.frameSheet.copy(isLoading = false, error = e.message ?: "The frames could not be read (${e.javaClass.simpleName})."))
                    } else {
                        state
                    }
                }
            }
        }
    }

    /** Close the frame sheet; a load that finishes afterwards is dropped. */
    fun onFramesClose() = _uiState.update { it.copy(frameSheet = null) }

    /** Reload the list, and keep reloading once a second only while a job is still waiting or running. */
    private fun watchJobs() {
        if (watching?.isActive == true) return
        watching = viewModelScope.launch {
            do {
                val (videos, total) = withContext(Dispatchers.IO) { repository.listWithJobs() to repository.count() }
                val lastSeen = withContext(Dispatchers.IO) { repository.lastSeen() }
                val ready = videos.filter { it.video.status == "ready" }
                val fresh = knownReady?.let { known -> ready.firstOrNull { it.video.videoId !in known } }
                knownReady = ready.map { it.video.videoId }.toSet()
                val notice = fresh?.let { "Your video from ${NOTICE_DATE.format(Instant.parse(it.video.recordedAt).atZone(ZoneId.systemDefault()))} is ready to search." }
                _uiState.update { it.copy(videos = videos, totalVideos = total, lastSeen = lastSeen, readyNotice = notice ?: it.readyNotice) }
                val busy = videos.any { it.jobStatus == "queued" || it.jobStatus == "running" }
                if (busy) delay(1000)
            } while (busy)
        }
    }

    companion object {
        private val NOTICE_DATE = DateTimeFormatter.ofPattern("d MMM", Locale.ENGLISH)

        fun provideFactory(
            capture: VideoCapture,
            repository: VideoRepository,
            startProcessing: () -> Unit,
            retryJob: (Long) -> Unit,
        ): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T =
                    VideoViewModel(capture, repository, startProcessing, retryJob) as T
            }
    }
}
