package com.eykon.memory.ui.viewmodels

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.eykon.memory.capture.TextCaptureService
import com.eykon.memory.data.MemoryDao
import com.eykon.memory.data.MemoryRecord
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

data class AddMemoryUiState(
    val inputText: String = "",
    val savedMessage: String? = null,
    val errorMessage: String? = null,
    val isSaving: Boolean = false,
    val voice: Voice = Voice.IDLE,
    val currentSourceType: String = "text"
)

/** A spoken note (EYKO-179) is recorded by [recorder] and written down by [transcribe] on the phone, then shown to check before saving. */
class AddMemoryViewModel(
    private val dao: MemoryDao,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val recorder: QuestionRecorder? = null,
    private val transcribe: suspend (File) -> String = { "" },
) : ViewModel() {

    private val _uiState = MutableStateFlow(AddMemoryUiState())
    val uiState: StateFlow<AddMemoryUiState> = _uiState.asStateFlow()
    private var autoStop: Job? = null

    // Real-time reactive flow of memories from Room SQLite
    val memories: StateFlow<List<MemoryRecord>> = dao.getAllAsFlow()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyList()
        )

    fun onInputTextChanged(newText: String) {
        _uiState.update {
            it.copy(
                inputText = newText,
                errorMessage = null,
                savedMessage = null
            )
        }
    }

    fun onSpeechResult(spokenText: String) {
        _uiState.update {
            it.copy(
                inputText = spokenText,
                currentSourceType = "audio",
                errorMessage = null,
                savedMessage = "Written down on the phone. Check or edit it, then save."
            )
        }
    }

    fun onSpeechError(error: String) {
        _uiState.update {
            it.copy(
                errorMessage = error
            )
        }
    }

    /** EYKO-179: the mic button. Start listening, or stop and write down what was said, on the phone (no Google recogniser). */
    fun onVoiceTapped() {
        when (_uiState.value.voice) {
            Voice.IDLE -> startListening()
            Voice.LISTENING -> stopListening()
            Voice.UNDERSTANDING -> Unit
        }
    }

    private fun startListening() {
        val rec = recorder ?: return onSpeechError("Voice is not available on this phone. Type the note instead.")
        rec.start().onFailure { return onSpeechError("Could not use the microphone: ${it.message}. Type the note instead.") }
        _uiState.update { it.copy(voice = Voice.LISTENING, errorMessage = null, savedMessage = null) }
        autoStop = viewModelScope.launch { delay(MAX_LISTEN_MS); stopListening() }
    }

    private fun stopListening() {
        val rec = recorder ?: return
        if (_uiState.value.voice != Voice.LISTENING) return
        autoStop?.cancel()
        _uiState.update { it.copy(voice = Voice.UNDERSTANDING) }
        viewModelScope.launch {
            val heard = try {
                withContext(ioDispatcher) { transcribe(rec.stop().getOrThrow()) }
            } catch (e: Exception) {
                _uiState.update { it.copy(voice = Voice.IDLE, errorMessage = "Could not understand the recording: ${e.message ?: e.javaClass.simpleName}") }
                return@launch
            }
            _uiState.update { it.copy(voice = Voice.IDLE) }
            if (heard.isBlank()) onSpeechError("I did not hear anything. Tap Speak and try again, or type the note.")
            else onSpeechResult(heard)
        }
    }

    fun saveMemory() {
        val currentText = _uiState.value.inputText
        val currentSource = _uiState.value.currentSourceType

        viewModelScope.launch {
            try {
                _uiState.update { it.copy(isSaving = true, errorMessage = null) }
                val records = TextCaptureService.createMemoriesFromText(
                    text = currentText,
                    sourceType = currentSource
                )
                val ids = dao.insertAll(records)

                _uiState.update {
                    it.copy(
                        inputText = "",
                        currentSourceType = "text",
                        savedMessage = "Memory saved! (IDs: ${ids.joinToString()})",
                        errorMessage = null,
                        isSaving = false
                    )
                }
            } catch (e: IllegalArgumentException) {
                _uiState.update {
                    it.copy(
                        errorMessage = e.message ?: "Invalid memory text",
                        savedMessage = null,
                        isSaving = false
                    )
                }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        errorMessage = "Storage error: ${e.localizedMessage}",
                        savedMessage = null,
                        isSaving = false
                    )
                }
            }
        }
    }

    override fun onCleared() {
        recorder?.cancel()
        super.onCleared()
    }

    companion object {
        /** A spoken note may be longer than a question; listening stops by itself after this. */
        const val MAX_LISTEN_MS = 60_000L

        fun provideFactory(dao: MemoryDao, recorder: QuestionRecorder, transcribe: suspend (File) -> String): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    require(modelClass.isAssignableFrom(AddMemoryViewModel::class.java)) { "Unknown ViewModel class: ${modelClass.name}" }
                    return AddMemoryViewModel(dao, recorder = recorder, transcribe = transcribe) as T
                }
            }
    }
}
