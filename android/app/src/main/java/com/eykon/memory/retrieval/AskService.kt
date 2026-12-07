package com.eykon.memory.retrieval

import android.util.Log
import androidx.sqlite.db.SupportSQLiteDatabase
import com.eykon.memory.MemoryApp
import com.eykon.memory.data.MemoryDao
import com.eykon.memory.ml.embedder.BgeEmbedder
import com.eykon.memory.video.VideoSearch
import com.eykon.memory.video.VideoSpeech
import com.eykon.memory.video.VideoVectors
import java.io.File

/**
 * The one entry point of the Ask screen (EYKO-151): `ask(question)` searches the notes and the videos and returns one
 * answer with proof ([AskAnswer] holds the rules). Channels:
 *  - "notes"        keyword search of typed and spoken notes (fts4 on memories)                     decides
 *  - "frames"       MobileCLIP text-to-frame search, only frames at or over [FRAME_CUTOFF]            decides
 *  - "video_words"  keyword search of captions and transcripts (fts4 on video_texts)                 decides
 *  - "video_meaning" bge-small cosine over the same captions and transcripts                         ranks only
 * A channel that fails (a model file missing) is logged and left empty; the others still answer.
 */
class AskService(private val dao: MemoryDao, private val db: () -> SupportSQLiteDatabase) {

    companion object {
        private const val TAG = "EykonAsk"
        private const val POOL = 20

        /**
         * EYKO-138, measured 30 Nov (`docs/results/2026-11-30-search-not-found.md`): the best frame's MobileCLIP cosine.
         * On 8 EPIC-Kitchens clips it kept 90 % of present things and turned away 79 % (tuning) / 86 % (held out) of absent ones.
         */
        const val FRAME_CUTOFF = 0.2407f
        val DECIDING = setOf("notes", "frames", "video_words")
    }

    suspend fun ask(question: String): Answer {
        val started = System.nanoTime()
        val words = AskAnswer.contentWords(question)
        val lists = linkedMapOf(
            "notes" to channel("notes") { notes(words) },
            "frames" to channel("frames") { frames(words) },
            "video_words" to channel("video_words") { videoWords(words) },
            "video_meaning" to channel("video_meaning") { videoMeaning(question, words) },
        )
        val answer = AskAnswer.answer(lists, DECIDING, words.size, AskAnswer.isWhere(question)).copy(ms = (System.nanoTime() - started) / 1_000_000)
        Log.i(TAG, "ask \"$question\" words=$words hits=${lists.mapValues { it.value.size }} found=${answer.found} " +
            "proofs=${answer.proofs.map { it.channel }} in ${answer.ms} ms")
        return answer
    }

    private inline fun channel(name: String, search: () -> List<Proof>): List<Proof> =
        try { search() } catch (e: Exception) { Log.w(TAG, "channel $name failed: ${e.javaClass.simpleName}: ${e.message}"); emptyList() }

    private suspend fun notes(words: List<String>): List<Proof> {
        val query = AskAnswer.ftsQuery(words) ?: return emptyList()
        // More of the question's words first, as in videoWords (fts4 returns matches unranked; found on the Pixel, 30 Nov)
        return AskAnswer.byWordsMatched(dao.searchFts(query, POOL * 5), words) { it.text }.take(POOL).map { n ->
            Proof("note:${n.id}", Kind.NOTE, "notes", AskAnswer.whenText(n.timestamp), text = n.text, matched = AskAnswer.matched(n.text, AskAnswer.stems(words)))
        }
    }

    private fun frames(words: List<String>): List<Proof> {
        if (words.isEmpty()) return emptyList()
        val database = db()
        val stems = AskAnswer.stems(words)
        return VideoSearch.frames(database, words.joinToString(" ")).filter { it.score >= FRAME_CUTOFF }.map { h ->
            val heard = said(database, h.videoId, h.tS)
            Proof(AskAnswer.videoKey(h.videoId, h.tS), Kind.VIDEO, "frames", AskAnswer.whenText(h.recordedAt, h.tS), text = h.caption,
                videoId = h.videoId, atS = h.tS, framePath = h.file.absolutePath, quote = heard?.let { AskAnswer.snippet(it, words) },
                matched = AskAnswer.matched(h.caption, stems) + AskAnswer.matched(heard, stems), startS = h.startS, endS = h.endS)
        }
    }

    private class TextRow(
        val id: Long, val videoId: String, val source: String, val startS: Double, val text: String, val recordedAt: String, val filePath: String,
        val wordStarts: String?,
    )

    private fun rows(database: SupportSQLiteDatabase, where: String, args: Array<Any?>): List<TextRow> = database.query(
        "SELECT t.video_id, t.source, t.start_s, t.text, v.recorded_at, v.file_path, t.id, c.word_starts FROM video_texts t " +
            "JOIN videos v ON v.video_id = t.video_id LEFT JOIN transcript_chunks c ON t.source = 'transcript' AND c.id = t.ref_id " +
            "WHERE v.status = 'ready' AND $where", args,
    ).use { c ->
        buildList {
            while (c.moveToNext()) add(TextRow(c.getLong(6), c.getString(0), c.getString(1), c.getDouble(2), c.getString(3), c.getString(4), c.getString(5),
                if (c.isNull(7)) null else c.getString(7)))
        }
    }

    /**
     * A caption is at its frame's second. A transcript chunk (195 words) is at its first word the question matched
     * (EYKO-178), not at the chunk's start; chunks written before word times existed fall back to the chunk's start.
     */
    private fun textProof(database: SupportSQLiteDatabase, r: TextRow, channel: String, words: List<String>): Proof {
        val stems = AskAnswer.stems(words)
        val atS = if (r.source != "transcript") r.startS
            else VideoSpeech.decodeStarts(r.wordStarts).getOrNull(AskAnswer.firstMatchIndex(r.text, stems)) ?: r.startS
        return Proof(
            AskAnswer.videoKey(r.videoId, atS), Kind.VIDEO, channel, AskAnswer.whenText(r.recordedAt, atS),
            text = if (r.source == "caption") r.text else null, videoId = r.videoId, atS = atS, framePath = frameNear(database, r.videoId, r.filePath, atS),
            quote = if (r.source == "transcript") AskAnswer.snippet(r.text, words) else null, matched = AskAnswer.matched(r.text, stems),
        )
    }

    /** Keyword hits, the ones with more of the question's words first (fts4 on the phone has no bm25; EYKO-21 is later). */
    private fun videoWords(words: List<String>): List<Proof> {
        val query = AskAnswer.ftsQuery(words) ?: return emptyList()
        val database = db()
        val hits = rows(database, "t.id IN (SELECT docid FROM video_texts_fts WHERE video_texts_fts MATCH ?)", arrayOf(query))
        return AskAnswer.byWordsMatched(hits, words) { it.text }.take(POOL).map { textProof(database, it, "video_words", words) }
    }

    private fun videoMeaning(question: String, words: List<String>): List<Proof> {
        val database = db()
        val all = VideoVectors.scores(database, "text_vec", BgeEmbedder.embed(MemoryApp.instance, question))
        if (all.ids.isEmpty()) return emptyList()
        val top = VideoVectors.rankDescending(all.scores).take(POOL).map { all.ids[it] }
        val order = top.withIndex().associate { (i, id) -> id to i }
        return rows(database, "t.id IN (${top.joinToString(",")})", emptyArray())
            .sortedBy { order[it.id] ?: Int.MAX_VALUE }.map { textProof(database, it, "video_meaning", words) }
    }

    /** The whole transcript chunk said around [atS] in this video, if any. */
    private fun said(database: SupportSQLiteDatabase, videoId: String, atS: Double): String? =
        database.query("SELECT text FROM transcript_chunks WHERE video_id = ? AND start_s <= ? AND end_s >= ? ORDER BY start_s LIMIT 1", arrayOf(videoId, atS + 5, atS - 5))
            .use { c -> if (c.moveToFirst()) c.getString(0) else null }

    /** The kept frame nearest [atS], as a file (frames.path is relative to the folder of all videos). */
    private fun frameNear(database: SupportSQLiteDatabase, videoId: String, filePath: String, atS: Double): String? {
        val videosDir = File(filePath).parentFile?.parentFile ?: return null
        return database.query("SELECT path FROM frames WHERE video_id = ? AND kept = 1 ORDER BY ABS(t_s - ?) LIMIT 1", arrayOf(videoId, atS))
            .use { c -> if (c.moveToFirst()) File(videosDir, c.getString(0)).absolutePath else null }
    }
}
