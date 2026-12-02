package com.eykon.memory.video

import com.eykon.memory.ml.embedder.TokenizerHelper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.sin

/** EYKO-7 and EYKO-8: the parts of the speech stages that need no model. */
class VideoSpeechTest {
    private val rate = 16_000

    private fun tone(seconds: Double, amp: Float = 0.3f) = FloatArray((seconds * rate).toInt()) { amp * sin(2 * PI * 440 * it / rate).toFloat() }
    private fun silence(seconds: Double) = FloatArray((seconds * rate).toInt())

    @Test
    fun aToneBetweenSilencesIsOneSoundSegment() {
        val samples = silence(1.0) + tone(1.5) + silence(2.0)
        val segs = VideoSpeech.segments(samples, emptyList(), rate)
        assertEquals(1, segs.size)
        val s = segs.single()
        assertEquals(false, s.speech)
        assertEquals(1.0, s.start, 0.1)
        assertEquals(2.5, s.end, 0.1)
        assertTrue("a 0.3 amplitude tone is about -13 dB, got ${s.db}", s.db > -15 && s.db < -11)
    }

    @Test
    fun pureSilenceMakesNoRowsAndNoMinusInfinity() {
        assertEquals(emptyList<VideoSpeech.Segment>(), VideoSpeech.segments(silence(3.0), emptyList(), rate))
        assertEquals(-180.0, VideoSpeech.loudness(silence(1.0), 0, rate), 1e-9)
    }

    @Test
    fun soundsAreOnlyLookedForBetweenSpeechAndShortOnesAreDropped() {
        val samples = tone(2.0) + silence(1.0) + tone(0.2) + silence(1.0)
        val segs = VideoSpeech.segments(samples, listOf(0.0 to 2.0), rate)
        assertEquals(listOf(true), segs.map { it.speech }) // the 0.2 s blip is under 0.3 s
        assertEquals(segs, VideoSpeech.segments(samples, listOf(0.0 to 2.0), rate)) // same input, same rows
    }

    @Test
    fun chunksMatchThePhase1NotesChunker() {
        val words = List(500) { Word("w$it", it * 0.5, it * 0.5 + 0.4, 0.9) }
        val chunks = VideoSpeech.chunks(words)
        assertEquals(TokenizerHelper.chunkText(words.joinToString(" ") { it.text }), chunks.map { it.text })
        assertEquals(0.0, chunks.first().start, 1e-9)
        assertEquals(words.last().end, chunks.last().end, 1e-9)
        assertEquals(165 * 0.5, chunks[1].start, 1e-9) // second chunk starts 195 - 30 words in
        assertTrue(chunks.all { kotlin.math.abs(it.confidence - 0.9) < 1e-9 })
        assertEquals(emptyList<VideoSpeech.Chunk>(), VideoSpeech.chunks(emptyList()))
    }

    @Test
    fun eachChunkKeepsItsWordsStartTimes() {
        // EYKO-178: a word 120 s into a chunk must be findable at its own second, not at the chunk's start.
        val words = List(300) { Word("w$it", 10.0 + it, 10.5 + it, 0.9) }
        val chunks = VideoSpeech.chunks(words)
        assertEquals(chunks.first().text.split(" ").size, chunks.first().wordStarts.size)
        assertEquals(130.0, chunks.first().wordStarts[120], 1e-9)
        assertEquals(chunks[1].start, chunks[1].wordStarts.first(), 1e-9)
        val stored = VideoSpeech.encodeStarts(listOf(12.345, 248.0, 0.0))
        assertEquals("12.35,248.00,0.00", stored)
        assertEquals(listOf(12.35, 248.0, 0.0), VideoSpeech.decodeStarts(stored))
        assertEquals(emptyList<Double>(), VideoSpeech.decodeStarts(null))
    }

    @Test
    fun tokensBecomeWordsSpreadOverTheSegment() {
        val names = listOf("<unk>", "<s>", "</s>", "▁where", "▁are", "▁my", "▁ke", "ys", "<0x3F>")
        val tokens = listOf(3 to 0.9f, 4 to 0.8f, 5 to 0.7f, 6 to 1.0f, 7 to 0.6f, 8 to 0.5f)
        val words = SpeechEngine.toWords(tokens, names, 10.0, 14.0)
        assertEquals(listOf("where", "are", "my", "keys?"), words.map { it.text })
        assertEquals(10.0, words.first().start, 1e-9)
        assertEquals(14.0, words.last().end, 1e-9)
        assertEquals(0.7, words.last().prob, 1e-6) // mean of 1.0, 0.6, 0.5
    }
}
