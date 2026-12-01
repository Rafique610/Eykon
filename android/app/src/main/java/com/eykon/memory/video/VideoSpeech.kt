package com.eykon.memory.video

import android.util.Log
import androidx.sqlite.db.SupportSQLiteDatabase
import com.eykon.memory.MemoryApp
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Head 9 on the phone. Stage "speech" (EYKO-7): the video's 16 kHz WAV becomes speech segments (Silero) and loud
 * non-speech segments between them (a door, keys); long silence is not stored. Stage "transcribe" (EYKO-8): each speech
 * segment's words (Moonshine), joined and cut into the Phase 1 chunk sizes, go to transcript_chunks, which
 * "embed_texts" then makes searchable by keyword and by meaning. The engine itself is only in [SpeechEngine].
 */
object VideoSpeech {
    private const val TAG = "EykonVideo"
    private const val WAV_HEADER = 44
    const val LOUD_DB = -40.0 // starting value: windows louder than this, between speech, count as a sound
    const val MIN_SOUND_S = 0.3 // starting value: shorter loud runs are dropped
    private const val SOUND_WINDOW_S = 0.1
    const val CHUNK_WORDS = 195 // the phone's Phase 1 chunk (~256 tokens), as TokenizerHelper.chunkText
    const val OVERLAP_WORDS = 30 // ~40 tokens

    data class Segment(val start: Double, val end: Double, val speech: Boolean, val db: Double)
    /** [wordStarts]: each word of [text] (split on spaces) and its start second (EYKO-178). */
    data class Chunk(val start: Double, val end: Double, val confidence: Double, val text: String, val wordStarts: List<Double> = emptyList())

    fun runSegments(db: SupportSQLiteDatabase, videoId: String) {
        val started = System.nanoTime()
        val samples = readWav(wavOf(db, videoId))
        val speech = SpeechEngine.speechSegments(MemoryApp.instance, samples)
        val segments = segments(samples, speech)
        db.beginTransaction()
        try {
            db.execSQL("DELETE FROM audio_segments WHERE video_id = ?", arrayOf(videoId))
            db.compileStatement("INSERT INTO audio_segments (video_id, start_s, end_s, is_speech, loudness_db) VALUES (?, ?, ?, ?, ?)").use { st ->
                for (s in segments) {
                    st.bindString(1, videoId); st.bindDouble(2, s.start); st.bindDouble(3, s.end)
                    st.bindLong(4, if (s.speech) 1 else 0); st.bindDouble(5, s.db)
                    st.executeInsert()
                }
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        val speechS = segments.filter { it.speech }.sumOf { it.end - it.start }
        Log.i(TAG, "speech $videoId: ${segments.count { it.speech }} speech + ${segments.count { !it.speech }} sound segments, " +
            "${"%.1f".format(speechS)} s of speech in ${"%.1f".format(samples.size.toDouble() / SpeechEngine.RATE)} s, ${(System.nanoTime() - started) / 1_000_000} ms")
    }

    fun runTranscribe(db: SupportSQLiteDatabase, videoId: String) {
        val speech = db.query("SELECT start_s, end_s FROM audio_segments WHERE video_id = ? AND is_speech = 1 ORDER BY start_s", arrayOf(videoId)).use { c ->
            buildList { while (c.moveToNext()) add(c.getDouble(0) to c.getDouble(1)) }
        }
        val started = System.nanoTime()
        val words = if (speech.isEmpty()) emptyList() else {
            val samples = readWav(wavOf(db, videoId))
            try {
                speech.flatMap { (s, e) ->
                    val from = (s * SpeechEngine.RATE).toInt().coerceIn(0, samples.size)
                    val to = (e * SpeechEngine.RATE).toInt().coerceIn(from, samples.size)
                    if (to - from < SpeechEngine.RATE / 10) emptyList() else SpeechEngine.words(MemoryApp.instance, samples.copyOfRange(from, to), s)
                }
            } finally {
                SpeechEngine.release()
            }
        }
        val chunks = chunks(words)
        db.beginTransaction()
        try {
            db.execSQL("DELETE FROM transcript_chunks WHERE video_id = ?", arrayOf(videoId))
            db.compileStatement("INSERT INTO transcript_chunks (video_id, start_s, end_s, language, speaker, confidence, text, word_starts) VALUES (?, ?, ?, 'en', NULL, ?, ?, ?)").use { st ->
                for (c in chunks) {
                    st.bindString(1, videoId); st.bindDouble(2, c.start); st.bindDouble(3, c.end)
                    st.bindDouble(4, c.confidence); st.bindString(5, c.text); st.bindString(6, encodeStarts(c.wordStarts))
                    st.executeInsert()
                }
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        val ms = (System.nanoTime() - started) / 1_000_000
        val speechS = speech.sumOf { it.second - it.first }
        Log.i(TAG, "transcribe $videoId: ${words.size} words in ${chunks.size} chunks from ${"%.1f".format(speechS)} s of speech in $ms ms " +
            "(${"%.2f".format(if (ms > 0) speechS * 1000 / ms else 0.0)} s of audio a second)")
    }

    private fun wavOf(db: SupportSQLiteDatabase, videoId: String): File =
        db.query("SELECT file_path FROM videos WHERE video_id = ?", arrayOf(videoId)).use { c ->
            if (!c.moveToFirst()) throw IllegalStateException("video $videoId is not in the database")
            File(File(c.getString(0)).parentFile, VideoSplit.AUDIO_FILE)
        }

    /** The 16-bit mono WAV written by "split", as samples in -1..1; no file or no sound gives an empty array. */
    internal fun readWav(file: File): FloatArray {
        if (!file.exists() || file.length() <= WAV_HEADER) return FloatArray(0)
        val bytes = ByteArray((file.length() - WAV_HEADER).toInt())
        RandomAccessFile(file, "r").use { it.seek(WAV_HEADER.toLong()); it.readFully(bytes) }
        val shorts = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
        return FloatArray(shorts.remaining()) { shorts.get(it) / 32768f }
    }

    /** 20·log10(rms) of samples[from, to), never minus infinity on silence. */
    internal fun loudness(samples: FloatArray, from: Int, to: Int): Double {
        if (to <= from) return 20 * log10(1e-9)
        var sum = 0.0
        for (i in from until to) sum += samples[i].toDouble() * samples[i]
        return 20 * log10(max(sqrt(sum / (to - from)), 1e-9))
    }

    /** Speech segments with their loudness, plus loud runs (100 ms windows over -40 dB, at least 0.3 s) in the gaps. */
    internal fun segments(samples: FloatArray, speech: List<Pair<Double, Double>>, rate: Int = SpeechEngine.RATE): List<Segment> {
        val out = speech.map { (s, e) -> Segment(s, e, true, loudness(samples, (s * rate).toInt(), min((e * rate).toInt(), samples.size))) }.toMutableList()
        val total = samples.size.toDouble() / rate
        val gaps = (listOf(0.0 to 0.0) + speech + listOf(total to total)).zipWithNext { a, b -> a.second to b.first }.filter { it.second > it.first }
        val win = (SOUND_WINDOW_S * rate).toInt()
        for ((gs, ge) in gaps) {
            var runStart = -1
            var w = (gs * rate).toInt()
            val end = min((ge * rate).toInt(), samples.size)
            while (w + win <= end) {
                val loud = loudness(samples, w, w + win) > LOUD_DB
                if (loud && runStart < 0) runStart = w
                if (!loud && runStart >= 0) { addSound(out, samples, runStart, w, rate); runStart = -1 }
                w += win
            }
            if (runStart >= 0) addSound(out, samples, runStart, w, rate)
        }
        return out.sortedBy { it.start }
    }

    private fun addSound(out: MutableList<Segment>, samples: FloatArray, from: Int, to: Int, rate: Int) {
        if ((to - from).toDouble() / rate >= MIN_SOUND_S) out += Segment(from.toDouble() / rate, to.toDouble() / rate, false, loudness(samples, from, to))
    }

    /** Word start seconds as stored in transcript_chunks.word_starts: "12.34,12.80,…" (two decimals). */
    fun encodeStarts(starts: List<Double>): String = starts.joinToString(",") { "%.2f".format(java.util.Locale.ROOT, it) }

    /** The stored word starts; empty for chunks written before EYKO-178 (NULL) or anything unreadable. */
    fun decodeStarts(stored: String?): List<Double> =
        stored?.takeIf { it.isNotBlank() }?.split(",")?.mapNotNull { it.toDoubleOrNull() }.orEmpty()

    /** The whole video's words cut like TokenizerHelper.chunkText (195 words, 30 overlap); times from the words. */
    internal fun chunks(words: List<Word>): List<Chunk> {
        if (words.isEmpty()) return emptyList()
        val out = mutableListOf<Chunk>()
        var i = 0
        while (i < words.size) {
            val end = min(i + CHUNK_WORDS, words.size)
            val part = words.subList(i, end)
            out += Chunk(part.first().start, part.last().end, part.map { it.prob }.average(), part.joinToString(" ") { it.text }, part.map { it.start })
            if (end == words.size) break
            i += CHUNK_WORDS - OVERLAP_WORDS
        }
        return out
    }
}
