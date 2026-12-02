package com.eykon.memory.ui.viewmodels

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.eykon.memory.data.MemoryDao
import com.eykon.memory.retrieval.Answer
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The one Ask screen (EYKO-151): a question, then one answer with its proofs from notes and videos. */
data class AskQuestionUiState(
    val query: String = "",
    val isLoading: Boolean = false,
    /** The question the shown [answer] is for; null until something was asked. */
    val askedFor: String? = null,
    val answer: Answer? = null,
    val errorMessage: String? = null,
    val memoryCount: Int = 0,
)

/**
 * [ask] searches notes and videos and returns the answer with proof (`AskService.ask`). The answer is a template from the
 * top proof; the language-model answer comes after the screen works end to end (owner's decision, 30 Nov).
 */
class AskQuestionViewModel(
    private val dao: MemoryDao,
    private val ask: suspend (String) -> Answer,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : ViewModel() {

    private val _uiState = MutableStateFlow(AskQuestionUiState())
    val uiState: StateFlow<AskQuestionUiState> = _uiState.asStateFlow()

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
        fun provideFactory(dao: MemoryDao, ask: suspend (String) -> Answer): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                require(modelClass.isAssignableFrom(AskQuestionViewModel::class.java)) { "Unknown ViewModel class: ${modelClass.name}" }
                return AskQuestionViewModel(dao, ask) as T
            }
        }
    }
}
