package com.eykon.memory.ui.viewmodels

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.eykon.memory.data.MemoryDao
import com.eykon.memory.retrieval.Answer
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** EYKO-179: where a spoken question is. */
enum class Voice { IDLE, LISTENING, UNDERSTANDING }

/** Records a spoken question or note; the app's is `AudioCaptureService` into a cache file (MainActivity). */
interface QuestionRecorder {
    fun start(): Result<Unit>
    suspend fun stop(): Result<File>
    fun cancel()
}

/** The one Ask screen (EYKO-151): a question, then one answer with its proofs from notes and videos. */
data class AskQuestionUiState(
    val query: String = "",
    val isLoading: Boolean = false,
    /** The question the shown [answer] is for; null until something was asked. */
    val askedFor: String? = null,
    val answer: Answer? = null,
    val errorMessage: String? = null,
    val memoryCount: Int = 0,
    val voice: Voice = Voice.IDLE,
)

/**
 * [ask] searches notes and videos and returns the answer with proof (`AskService.ask`). The answer is a template from the
 * top proof; the language-model answer comes after the screen works end to end (owner's decision, 30 Nov).
 * A spoken question (EYKO-179) is recorded by [recorder] and written down by [transcribe] on the phone, then asked as if typed.
 */
class AskQuestionViewModel(
    private val dao: MemoryDao,
    private val ask: suspend (String) -> Answer,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val recorder: QuestionRecorder? = null,
    private val transcribe: suspend (File) -> String = { "" },
) : ViewModel() {

    private val _uiState = MutableStateFlow(AskQuestionUiState())
    val uiState: StateFlow<AskQuestionUiState> = _uiState.asStateFlow()
    private var autoStop: Job? = null

    init {
        viewModelScope.launch { dao.getAllAsFlow().collect { records -> _uiState.update { it.copy(memoryCount = records.size) } } }
    }

    fun onQueryChanged(newQuery: String) = _uiState.update { it.copy(query = newQuery, errorMessage = null) }

    /** A spoken question is asked straight away. */
    fun onSpeechResult(spokenText: String) {
        _uiState.update { it.copy(query = spokenText, errorMessage = null) }
        askQuestion(spokenText)
    }

    fun onSpeechError(error: String) = _uiState.update { it.copy(errorMessage = error) }

    /** The mic button: start listening, or stop and write down what was said. Needs the microphone permission first. */
    fun onVoiceTapped() {
        when (_uiState.value.voice) {
            Voice.IDLE -> startListening()
            Voice.LISTENING -> stopListening()
            Voice.UNDERSTANDING -> Unit
        }
    }

    private fun startListening() {
        val rec = recorder ?: return onSpeechError("Voice is not available on this phone. Type the question instead.")
        if (_uiState.value.isLoading) return
        rec.start().onFailure { return onSpeechError("Could not use the microphone: ${it.message}. Type the question instead.") }
        _uiState.update { it.copy(voice = Voice.LISTENING, errorMessage = null) }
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
            if (heard.isBlank()) onSpeechError("I did not hear a question. Tap Speak and try again, or type it.")
            else onSpeechResult(heard)
        }
    }

    override fun onCleared() {
        recorder?.cancel()
        super.onCleared()
    }

    fun askQuestion(explicitQuery: String? = null) {
        val question = (explicitQuery ?: _uiState.value.query).trim()
        if (question.isBlank()) {
            _uiState.update { it.copy(errorMessage = "Please type or speak a question.") }
            return
        }
        if (_uiState.value.isLoading) return
        _uiState.update { it.copy(query = question, isLoading = true, errorMessage = null) }
        viewModelScope.launch {
            try {
                val answer = withContext(ioDispatcher) { ask(question) }
                _uiState.update { it.copy(isLoading = false, askedFor = question, answer = answer) }
            } catch (e: Exception) {
                _uiState.update { it.copy(isLoading = false, errorMessage = "Could not answer: ${e.message ?: e.javaClass.simpleName}") }
            }
        }
    }

    companion object {
        /** A question is a few seconds; listening stops by itself after this. */
        const val MAX_LISTEN_MS = 15_000L

        fun provideFactory(
            dao: MemoryDao, ask: suspend (String) -> Answer, recorder: QuestionRecorder, transcribe: suspend (File) -> String,
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                require(modelClass.isAssignableFrom(AskQuestionViewModel::class.java)) { "Unknown ViewModel class: ${modelClass.name}" }
                return AskQuestionViewModel(dao, ask, recorder = recorder, transcribe = transcribe) as T
            }
        }
    }
}
