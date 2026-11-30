package com.eykon.memory.video

import android.content.Context
import android.media.MediaMetadataRetriever
import android.util.Log
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * EYKO-7 and EYKO-8 on a real phone: each clip pushed to `files/speech_test/` (made by `task speech-clips`) goes
 * through the whole job, every stage, on its own in-memory database (never memories.db). For each clip it writes
 * `result-<name>.json` next to it: the speech segments, the transcript, the stage log numbers and peak memory, for the
 * laptop to score (`task speech-phone-score`). Needs the speech models and the other models in the models folder.
 */
@RunWith(AndroidJUnit4::class)
class VideoSpeechPhoneTest {
    private lateinit var context: Context
    private lateinit var helper: SupportSQLiteOpenHelper
    private lateinit var db: SupportSQLiteDatabase
    private lateinit var root: File

    @Before
    fun open() {
        context = ApplicationProvider.getApplicationContext()
        root = File(context.cacheDir, "speech_test").apply { deleteRecursively(); mkdirs() }
        val callback = object : SupportSQLiteOpenHelper.Callback(1) {
            override fun onConfigure(db: SupportSQLiteDatabase) = db.setForeignKeyConstraintsEnabled(true)
            override fun onCreate(db: SupportSQLiteDatabase) = VideoSchema.create(db)
            override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
        }
        helper = FrameworkSQLiteOpenHelperFactory().create(SupportSQLiteOpenHelper.Configuration.builder(context).name(null).callback(callback).build())
        db = helper.writableDatabase
    }

    @After
    fun close() {
        helper.close()
        root.deleteRecursively()
    }

    private fun peakMb(): Long = File("/proc/self/status").readLines().first { it.startsWith("VmHWM") }.filter { it.isDigit() }.toLong() / 1024

    private fun <T> rows(sql: String, vararg args: String, read: (android.database.Cursor) -> T): List<T> =
        db.query(sql, args).use { c -> buildList { while (c.moveToNext()) add(read(c)) } }

    @Test
    fun clipsWithSpeechGoThroughTheWholeJob() {
        val clips = File(context.getExternalFilesDir(null), "speech_test").listFiles { f -> f.extension == "mp4" }?.sortedBy { it.name }.orEmpty()
        assumeTrue("push the clips to files/speech_test first", clips.isNotEmpty())
        for (clip in clips) {
            val id = clip.nameWithoutExtension
            val folder = File(root, id).apply { mkdirs() }
            val file = File(folder, "$id.mp4").also { clip.copyTo(it, overwrite = true) }
            val duration = MediaMetadataRetriever().run { setDataSource(file.absolutePath); val ms = extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)!!.toLong(); release(); ms / 1000.0 }
            VideoRepository { db }.insert(Video(videoId = id, filePath = file.absolutePath, recordedAt = "2026-11-30T20:00:00Z", createdAt = "2026-11-30T20:00:00Z", durationS = duration))
            val jobs = VideoJobs { db }
            jobs.enqueue(id)
            val started = System.nanoTime()
            VideoWorker({ db }, jobs).drain()
            val jobS = (System.nanoTime() - started) / 1e9

            val (status, error) = rows("SELECT status, error FROM jobs WHERE video_id = ?", id) { it.getString(0) to it.getString(1) }.single()
            assertEquals("job error: $error", "done", status)
            val segments = rows("SELECT start_s, end_s, is_speech, loudness_db FROM audio_segments WHERE video_id = ? ORDER BY start_s", id) {
                JSONArray(listOf(it.getDouble(0), it.getDouble(1), it.getInt(2), it.getDouble(3)))
            }
            val chunks = rows("SELECT start_s, end_s, language, confidence, text FROM transcript_chunks WHERE video_id = ? ORDER BY start_s", id) {
                JSONObject().put("start_s", it.getDouble(0)).put("end_s", it.getDouble(1)).put("language", it.getString(2)).put("confidence", it.getDouble(3)).put("text", it.getString(4))
            }
            val searchable = rows("SELECT COUNT(*) FROM video_texts WHERE video_id = ? AND source = 'transcript'", id) { it.getInt(0) }.single()
            // A word from the transcript must be found by the keyword index, as the Ask screen will search it.
            val word = chunks.firstOrNull()?.getString("text")?.split(" ")?.firstOrNull { it.length > 4 && it.all(Char::isLetter) }
            val keywordHits = if (word == null) 0 else rows(
                "SELECT COUNT(*) FROM video_texts_fts f JOIN video_texts t ON t.id = f.docid WHERE video_texts_fts MATCH ? AND t.source = 'transcript' AND t.video_id = ?", word, id,
            ) { it.getInt(0) }.single()
            val out = JSONObject().put("clip", id).put("duration_s", duration).put("job_s", jobS).put("peak_mb", peakMb())
                .put("segments", JSONArray(segments)).put("chunks", JSONArray(chunks)).put("searchable_transcript_rows", searchable)
                .put("keyword", word).put("keyword_hits", keywordHits)
            File(clip.parentFile, "result-$id.json").writeText(out.toString(1))
            Log.i("EykonVideo", "speech test $id: ${duration}s clip, job ${"%.1f".format(jobS)} s, ${segments.size} segments, ${chunks.size} chunks, $searchable searchable, keyword '$word' hits $keywordHits, peak ${peakMb()} MB")
            assertTrue("$id: no transcript", chunks.isNotEmpty())
            assertEquals("$id: every chunk must be searchable", chunks.size, searchable)
            assertTrue("$id: the keyword '$word' is not found", keywordHits > 0)
            assertTrue("$id: chunk outside the video", chunks.all { it.getDouble("start_s") >= 0 && it.getDouble("end_s") <= duration + 1 })
        }
    }
}
