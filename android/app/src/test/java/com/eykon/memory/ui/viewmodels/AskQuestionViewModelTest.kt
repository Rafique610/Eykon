package com.eykon.memory.ui.viewmodels

import androidx.sqlite.db.SupportSQLiteQuery
import com.eykon.memory.data.MemoryDao
import com.eykon.memory.data.MemoryRecord
import com.eykon.memory.retrieval.Answer
import com.eykon.memory.retrieval.AskAnswer
import com.eykon.memory.retrieval.Kind
import com.eykon.memory.retrieval.Proof
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File

/** EYKO-151: the Ask screen's state around one `ask(question)` call (the search itself is AskAnswerTest and the phone run). */
@OptIn(ExperimentalCoroutinesApi::class)
class AskQuestionViewModelTest {

    private val testDispatcher = StandardTestDispatcher()
    private lateinit var fakeDao: FakeMemoryDao
    private lateinit var viewModel: AskQuestionViewModel
    private val asked = mutableListOf<String>()
    private var fail = false

    /** Answers from the fake notes only, like the real service would for a notes-only question. */
    private suspend fun fakeAsk(question: String): Answer {
        if (fail) throw IllegalStateException("model missing")
        asked += question
        val words = AskAnswer.contentWords(question)
        val notes = AskAnswer.ftsQuery(words)?.let { fakeDao.searchFts(it, 20) }.orEmpty()
            .map { Proof("note:${it.id}", Kind.NOTE, "notes", "2 Oct 10:00", text = it.text) }
        return AskAnswer.answer(mapOf("notes" to notes), setOf("notes"))
    }

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        fakeDao = FakeMemoryDao()
        viewModel = AskQuestionViewModel(dao = fakeDao, ask = ::fakeAsk, ioDispatcher = testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun testInitialState() = runTest {
        advanceUntilIdle()
        val state = viewModel.uiState.value
        assertEquals("", state.query)
        assertFalse(state.isLoading)
        assertNull(state.answer)
    }

    @Test
    fun testOnQueryChanged() = runTest {
        viewModel.onQueryChanged("When is my meeting?")
        assertEquals("When is my meeting?", viewModel.uiState.value.query)
        assertNull(viewModel.uiState.value.errorMessage)
    }

    @Test
    fun testAskQuestionBlankFailsValidation() = runTest {
        viewModel.onQueryChanged("   ")
        viewModel.askQuestion()
        advanceUntilIdle()
        val state = viewModel.uiState.value
        assertNotNull(state.errorMessage)
        assertNull(state.answer)
        assertTrue(asked.isEmpty())
    }

    @Test
    fun testAskQuestionAnswersWithProof() = runTest {
        fakeDao.insert(MemoryRecord(id = 1, text = "Dentist appointment is on Tuesday at 3pm.", timestamp = "2026-10-02T10:00:00"))
        advanceUntilIdle()
        viewModel.askQuestion("When is my dentist appointment?")
        advanceUntilIdle()
        val state = viewModel.uiState.value
        assertFalse(state.isLoading)
        assertEquals("When is my dentist appointment?", state.askedFor)
        assertTrue(state.answer!!.found)
        assertEquals(listOf("note:1"), state.answer!!.proofs.map { it.key })
        assertTrue(state.answer!!.text.contains("Dentist appointment"))
    }

    @Test
    fun testNothingMatchingSaysSoInsteadOfGuessing() = runTest {
        fakeDao.insert(MemoryRecord(id = 1, text = "Dentist appointment is on Tuesday.", timestamp = "2026-10-02T10:00:00"))
        advanceUntilIdle()
        viewModel.askQuestion("Where is my passport?")
        advanceUntilIdle()
        val answer = viewModel.uiState.value.answer!!
        assertFalse(answer.found)
        assertEquals(AskAnswer.NOT_FOUND, answer.text)
        assertTrue(answer.proofs.isEmpty())
    }

    @Test
    fun testOnSpeechResult_autoSubmitsQuery() = runTest {
        fakeDao.insert(MemoryRecord(id = 2, text = "My flight to Tokyo is on December 15th.", timestamp = "2026-10-02T10:00:00"))
        advanceUntilIdle()
        viewModel.onSpeechResult("When is my flight?")
        advanceUntilIdle()
        val state = viewModel.uiState.value
        assertEquals("When is my flight?", state.query)
        assertEquals(listOf("When is my flight?"), asked)
        assertTrue(state.answer!!.found)
    }

    @Test
    fun testAFailureIsShownNotSwallowed() = runTest {
        fail = true
        viewModel.askQuestion("Where are my keys?")
        advanceUntilIdle()
        val state = viewModel.uiState.value
        assertFalse(state.isLoading)
        assertTrue(state.errorMessage!!.contains("model missing"))
    }

    // ---- EYKO-179: a spoken question, recorded and written down on the phone ----

    private class FakeRecorder(var startFails: Boolean = false) : QuestionRecorder {
        var starts = 0; var stops = 0; var cancels = 0
        override fun start(): Result<Unit> = if (startFails) Result.failure(IllegalStateException("mic busy")) else Result.success(Unit).also { starts++ }
        override suspend fun stop(): Result<File> = Result.success(File("question.wav")).also { stops++ }
        override fun cancel() { cancels++ }
    }

    private fun voiceModel(recorder: FakeRecorder, heard: () -> String) =
        AskQuestionViewModel(dao = fakeDao, ask = ::fakeAsk, ioDispatcher = testDispatcher, recorder = recorder, transcribe = { heard() })

    @Test
    fun testSpeakThenStopAsksWhatWasHeard() = runTest {
        val rec = FakeRecorder()
        val vm = voiceModel(rec) { "where are my keys" }
        vm.onVoiceTapped()
        assertEquals(Voice.LISTENING, vm.uiState.value.voice)
        vm.onVoiceTapped()
        assertEquals(Voice.UNDERSTANDING, vm.uiState.value.voice)
        advanceUntilIdle()
        assertEquals(Voice.IDLE, vm.uiState.value.voice)
        assertEquals("where are my keys", vm.uiState.value.query)
        assertEquals(listOf("where are my keys"), asked)
        assertEquals(1 to 1, rec.starts to rec.stops)
    }

    @Test
    fun testNothingHeardSaysSoAndAsksNothing() = runTest {
        val vm = voiceModel(FakeRecorder()) { "" }
        vm.onVoiceTapped(); vm.onVoiceTapped()
        advanceUntilIdle()
        assertEquals(Voice.IDLE, vm.uiState.value.voice)
        assertTrue(vm.uiState.value.errorMessage!!.startsWith("I did not hear a question"))
        assertTrue(asked.isEmpty())
    }

    @Test
    fun testListeningStopsByItselfAfterTheLimit() = runTest {
        val rec = FakeRecorder()
        val vm = voiceModel(rec) { "did I see a giraffe" }
        vm.onVoiceTapped()
        testScheduler.advanceTimeBy(AskQuestionViewModel.MAX_LISTEN_MS - 1)
        testScheduler.runCurrent()
        assertEquals(Voice.LISTENING, vm.uiState.value.voice)
        advanceUntilIdle()
        assertEquals(1, rec.stops)
        assertEquals(listOf("did I see a giraffe"), asked)
    }

    @Test
    fun testMicrophoneFailureIsShownAndNothingStarts() = runTest {
        val vm = voiceModel(FakeRecorder(startFails = true)) { "x" }
        vm.onVoiceTapped()
        assertEquals(Voice.IDLE, vm.uiState.value.voice)
        assertTrue(vm.uiState.value.errorMessage!!.contains("mic busy"))
    }

    @Test
    fun testATranscriptionFailureIsShownNotSwallowed() = runTest {
        val vm = voiceModel(FakeRecorder()) { throw IllegalStateException("speech model missing") }
        vm.onVoiceTapped(); vm.onVoiceTapped()
        advanceUntilIdle()
        assertEquals(Voice.IDLE, vm.uiState.value.voice)
        assertTrue(vm.uiState.value.errorMessage!!.contains("speech model missing"))
        assertTrue(asked.isEmpty())
    }

    private class FakeMemoryDao : MemoryDao {
        val records = mutableListOf<MemoryRecord>()
        private val flow = MutableStateFlow<List<MemoryRecord>>(emptyList())

        override suspend fun insert(record: MemoryRecord): Long {
            val id = if (record.id == 0L) (records.size + 1).toLong() else record.id
            val saved = record.copy(id = id)
            records.add(saved)
            flow.value = records.toList()
            return id
        }

        override suspend fun insertAll(records: List<MemoryRecord>): List<Long> =
            records.map { insert(it) }

        override suspend fun getAll(): List<MemoryRecord> = records.toList()
        override fun getAllAsFlow(): Flow<List<MemoryRecord>> = flow.asStateFlow()
        override suspend fun getById(id: Long): MemoryRecord? = records.find { it.id == id }
        override suspend fun deleteById(id: Long): Int {
            val removed = records.removeIf { it.id == id }
            flow.value = records.toList()
            return if (removed) 1 else 0
        }
        override suspend fun count(): Int = records.size
        override suspend fun deleteAll(): Int {
            val count = records.size
            records.clear()
            flow.value = emptyList()
            return count
        }
        override suspend fun update(record: MemoryRecord): Int = 0

        override suspend fun searchFtsRaw(query: SupportSQLiteQuery): List<MemoryRecord> = emptyList()

        override suspend fun searchFts(query: String, limit: Int): List<MemoryRecord> {
            val queryTerms = query.split(" OR ")
                .map { it.trim().removeSuffix("*").lowercase() }
                .filter { it.isNotBlank() }

            return records.filter { record ->
                val lower = record.text.lowercase()
                queryTerms.any { term -> lower.contains(term) }
            }.take(limit)
        }
    }
}
