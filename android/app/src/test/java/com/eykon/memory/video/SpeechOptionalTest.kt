package com.eykon.memory.video

import android.app.Application
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import java.io.File
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * EYKO-182: a speech failure must not hide the video from search. Laptop run, real SQLite through Robolectric.
 * The real "speech" and "transcribe" stages from VideoPipeline run on a video with no audio file, so the speech stage throws.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class SpeechOptionalTest {

    private lateinit var helper: SupportSQLiteOpenHelper
    private lateinit var db: SupportSQLiteDatabase
    private lateinit var root: File
    private val name = "eyko182_jvm.db"
    private val context get() = RuntimeEnvironment.getApplication()
    private val at = "2026-12-03T10:00:00Z"

    @Before
    fun setUp() {
        context.deleteDatabase(name)
        root = File(context.cacheDir, "eyko182").apply { deleteRecursively(); mkdirs() }
        helper = FrameworkSQLiteOpenHelperFactory().create(
            SupportSQLiteOpenHelper.Configuration.builder(context).name(name).callback(object : SupportSQLiteOpenHelper.Callback(1) {
                override fun onCreate(db: SupportSQLiteDatabase) = VideoSchema.create(db)
                override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
                override fun onOpen(db: SupportSQLiteDatabase) = db.execSQL("PRAGMA foreign_keys = ON")
            }).build(),
        )
        db = helper.writableDatabase
    }

    @After
    fun tearDown() {
        helper.close()
        context.deleteDatabase(name)
        root.deleteRecursively()
    }

    private fun stage(name: String) = VideoPipeline.STAGES.first { it.first == name }

    @Test
    fun videoIsReadyWithItsFramesWhenSpeechFails() {
        val folder = File(root, "videos/v1").apply { File(this, "frames").mkdirs() } // no audio file: the speech stage throws
        db.execSQL(
            "INSERT INTO videos (video_id, file_path, recorded_at, created_at, status) VALUES ('v1', ?, ?, ?, 'processing')",
            arrayOf(File(folder, "v1.mp4").absolutePath, at, at),
        )
        db.execSQL("INSERT INTO frames (video_id, frame_no, t_s, path, kept) VALUES ('v1', 1, 0.0, 'v1/frames/000001.jpg', 1)")
        val jobs = VideoJobs { db }
        jobs.enqueue("v1")

        val worker = VideoWorker({ db }, jobs, listOf(stage("speech"), stage("transcribe"), "finish" to VideoFinish::run))
        worker.runOnce()

        assertEquals("ready", text("SELECT status FROM videos WHERE video_id = 'v1'"))
        assertEquals("done", text("SELECT status FROM jobs WHERE video_id = 'v1'"))
        assertEquals("1", text("SELECT COUNT(*) FROM frames WHERE video_id = 'v1' AND kept = 1"))
        assertEquals("0", text("SELECT COUNT(*) FROM audio_segments WHERE video_id = 'v1'"))
        assertEquals("0", text("SELECT COUNT(*) FROM transcript_chunks WHERE video_id = 'v1'"))
    }

    @Test
    fun halfWrittenRowsAreRemoved() {
        db.execSQL("INSERT INTO videos (video_id, file_path, recorded_at, created_at, status) VALUES ('v2', '/x/v2.mp4', ?, ?, 'processing')", arrayOf(at, at))
        val failing = VideoPipeline.optional("speech", "audio_segments") { d, id ->
            d.execSQL("INSERT INTO audio_segments (video_id, start_s, end_s, is_speech, loudness_db) VALUES (?, 0, 1, 1, -20)", arrayOf(id))
            throw IllegalStateException("speech model missing")
        }
        failing(db, "v2")
        assertEquals("0", text("SELECT COUNT(*) FROM audio_segments WHERE video_id = 'v2'"))
    }

    private fun text(sql: String): String = db.query(sql).use { it.moveToFirst(); it.getString(0) }
}
