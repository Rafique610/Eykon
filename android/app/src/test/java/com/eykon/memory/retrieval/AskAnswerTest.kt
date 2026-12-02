package com.eykon.memory.retrieval

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId

/** EYKO-151 (with EYKO-23 fusion, EYKO-24 answer): the rules of the one Ask screen, without a phone. */
class AskAnswerTest {
    private val deciding = setOf("notes", "frames", "video_words")

    private fun note(id: Int, text: String) = Proof("note:$id", Kind.NOTE, "notes", "2 Oct 10:00", text = text)
    private fun moment(video: String, at: Double, channel: String, caption: String? = null, quote: String? = null, frame: String? = null) =
        Proof(AskAnswer.videoKey(video, at), Kind.VIDEO, channel, "7 Oct 18:42", text = caption, videoId = video, atS = at, framePath = frame, quote = quote)

    @Test
    fun anAnswerOnlyInANoteComesBackAsANote() {
        val a = AskAnswer.answer(mapOf("notes" to listOf(note(1, "I left my keys on the table"))), deciding)
        assertTrue(a.found)
        assertEquals(Kind.NOTE, a.proofs.first().kind)
        assertEquals("Your note of 2 Oct 10:00: “I left my keys on the table”", a.text)
    }

    @Test
    fun anAnswerOnlyInAVideoComesBackAsAVideoMomentWithItsTimeAndQuote() {
        val a = AskAnswer.answer(mapOf("notes" to emptyList(), "frames" to listOf(moment("v1", 48.0, "frames", "keys on a hall table", quote = "they are on the table", frame = "/f.jpg"))), deciding)
        assertEquals(Kind.VIDEO, a.proofs.first().kind)
        assertEquals("In your video of 7 Oct 18:42, at 48 s: keys on a hall table. Said: “they are on the table”", a.text)
    }

    @Test
    fun whenBothHaveItTheOneMoreChannelsAgreeOnComesFirst() {
        val lists = mapOf(
            "notes" to listOf(note(1, "keys in the drawer")),
            "frames" to listOf(moment("v1", 48.0, "frames", "keys on a table", frame = "/f.jpg")),
            "video_words" to listOf(moment("v1", 52.0, "video_words", quote = "my keys are here")),
        )
        val a = AskAnswer.answer(lists, deciding)
        assertEquals(listOf(Kind.VIDEO, Kind.NOTE), a.proofs.map { it.kind })
        // the frame (48 s) and the words said at 52 s are the same 15 s slot, so one proof with both
        assertEquals("/f.jpg", a.proofs.first().framePath)
        assertEquals("my keys are here", a.proofs.first().quote)
        assertEquals(2, a.proofs.size)
    }

    @Test
    fun meaningOnlyHitsNeverAnswerAlone() {
        val a = AskAnswer.answer(mapOf("video_meaning" to listOf(moment("v1", 10.0, "video_meaning", "a dog in a garden"))), deciding)
        assertFalse(a.found)
        assertEquals(AskAnswer.NOT_FOUND, a.text)
        assertTrue(a.proofs.isEmpty())
    }

    @Test
    fun meaningHitsRaiseAProofThatADecidingChannelFoundButAddNoneOfTheirOwn() {
        val lists = mapOf(
            "notes" to listOf(note(1, "keys"), note(2, "car keys")),
            "video_meaning" to listOf(note(2, "car keys"), moment("v9", 5.0, "video_meaning", "a garden")),
        )
        val a = AskAnswer.answer(lists, deciding)
        assertEquals(listOf("note:2", "note:1"), a.proofs.map { it.key })
    }

    @Test
    fun nothingAtAllIsNotFound() {
        assertFalse(AskAnswer.answer(emptyMap(), deciding).found)
        assertFalse(AskAnswer.answer(mapOf("notes" to emptyList(), "frames" to emptyList()), deciding).found)
    }

    @Test
    fun keywordHitsWithMoreOfTheQuestionsWordsComeFirst() {
        // The Pixel case of 30 Nov: the note naming the dog came third behind two that only matched "dance" and "garden".
        val notes = listOf("we can dance in the garden", "not allowed to dance in the garden", "i just saw a dog walking by, he is dancing in the garden")
        val ranked = AskAnswer.byWordsMatched(notes, AskAnswer.contentWords("a dog dancing in the garden")) { it }
        assertEquals(notes[2], ranked.first())
    }

    @Test
    fun aTranscriptHoldingAllTheWordsBeatsAFrameMatchingOne() {
        // EYKO-177, the Pixel case of 1 Dec: a kit-clip frame captioned "keys, remote and desk" (two channels, one word)
        // came first for the meeting's "selling price is supposed to be twenty five Euro … remote control".
        val stems = AskAnswer.stems(AskAnswer.contentWords("what is the selling price of the remote"))
        val frame = moment("kit", 20.0, "frames", "keys, remote and desk", frame = "/f.jpg").copy(matched = AskAnswer.matched("keys, remote and desk", stems))
        val caption = moment("kit", 20.0, "video_words", "keys, remote and desk").copy(matched = AskAnswer.matched("keys, remote and desk", stems))
        val said = "selling price is supposed to be twenty five Euro for the remote control"
        val meeting = moment("meeting", 367.0, "video_words", quote = said).copy(matched = AskAnswer.matched(said, stems))
        val a = AskAnswer.answer(mapOf("frames" to listOf(frame), "video_words" to listOf(caption, meeting)), deciding)
        assertEquals("meeting", a.proofs.first().videoId)
        assertEquals(setOf("sell", "price", "remote"), a.proofs.first().matched)
    }

    @Test
    fun stemsFindOtherFormsOfAWord() {
        assertEquals(listOf("los", "sell", "key", "glass", "price"), AskAnswer.stems(listOf("losing", "selling", "keys", "glasses", "price")))
        assertEquals(setOf("los", "remote"), AskAnswer.matched("people lose them, where is my remote control", listOf("los", "remote")))
        assertEquals("los* OR remote*", AskAnswer.ftsQuery(listOf("losing", "remote")))
    }

    @Test
    fun theFirstMatchedWordIsFoundByItsPositionInTheChunk() {
        val text = "okay then tool training try out the whiteboard, participants can draw"
        assertEquals(7, AskAnswer.firstMatchIndex(text, AskAnswer.stems(listOf("whiteboard"))))
        assertEquals(-1, AskAnswer.firstMatchIndex(text, listOf("giraffe")))
    }

    @Test
    fun atMostFiveProofs() {
        val a = AskAnswer.answer(mapOf("notes" to List(9) { note(it, "keys $it") }), deciding)
        assertEquals(AskAnswer.TOP, a.proofs.size)
    }

    @Test
    fun questionWordsAreNotSearchedFor() {
        assertEquals(listOf("keys"), AskAnswer.contentWords("Where did I leave my keys?"))
        assertEquals(listOf("helmet", "garage"), AskAnswer.contentWords("Did I see the helmet in the garage?"))
        assertEquals("key* OR table*", AskAnswer.ftsQuery(listOf("keys", "table")))
        assertEquals(null, AskAnswer.ftsQuery(AskAnswer.contentWords("where is it?")))
    }

    @Test
    fun timesAreShownInThePhonesZoneWithTheMomentAdded() {
        val karachi = ZoneId.of("Asia/Karachi")
        assertEquals("7 Oct 18:42", AskAnswer.whenText("2026-10-07T13:41:12Z", 48.0, karachi))
        assertEquals("2 Oct 10:00", AskAnswer.whenText("2026-10-02T10:00:00", 0.0, karachi))
        assertEquals("48 s", AskAnswer.seconds(48.0))
        assertEquals("2 min 5 s", AskAnswer.seconds(125.4))
    }

    @Test
    fun aQuoteIsTheSentencePartAroundTheWord() {
        val text = "we talked about the budget for a long time and then about where the keys were left after the meeting ended"
        val s = AskAnswer.snippet(text, listOf("keys"), width = 40)
        assertTrue(s, s.contains("keys"))
        assertTrue(s, s.length <= 44)
    }
}
