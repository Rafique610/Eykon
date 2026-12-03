package com.eykon.memory.video

import android.app.Application
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import java.io.File
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** EYKO-66: deleting a saved video. Laptop run, real SQLite through Robolectric. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class VideoDeleteTest {

    private lateinit var helper: SupportSQLiteOpenHelper
    private lateinit var db: SupportSQLiteDatabase
    private lateinit var repository: VideoRepository
    private lateinit var root: File
    private val name = "eyko66_jvm.db"
    private val context get() = RuntimeEnvironment.getApplication()

    @Before
    fun setUp() {
        context.deleteDatabase(name)
        root = File(context.cacheDir, "eyko66").apply { deleteRecursively(); mkdirs() }
        helper = FrameworkSQLiteOpenHelperFactory().create(
            SupportSQLiteOpenHelper.Configuration.builder(context).name(name).callback(object : SupportSQLiteOpenHelper.Callback(1) {
                override fun onCreate(db: SupportSQLiteDatabase) = VideoSchema.create(db)
                override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
                override fun onOpen(db: SupportSQLiteDatabase) = db.execSQL("PRAGMA foreign_keys = ON") // as MemoryDatabase does
            }).build(),
        )
        db = helper.writableDatabase
        repository = VideoRepository { db }
    }

    @After
    fun tearDown() {
        helper.close()
        VideoVectors.clearCache()
        context.deleteDatabase(name)
        root.deleteRecursively()
    }

    private fun addVideo(id: String, at: String): File {
        val folder = File(root, "videos/$id").apply { File(this, "frames").mkdirs() }
        File(folder, "frames/000001.jpg").writeText("x")
        db.execSQL(
            "INSERT INTO videos (video_id, file_path, recorded_at, created_at, status) VALUES (?, ?, ?, ?, 'ready')",
            arrayOf(id, File(folder, "$id.mp4").absolutePath, at, at),
        )
        db.execSQL("INSERT INTO jobs (video_id, status, created_at, updated_at) VALUES (?, 'done', ?, ?)", arrayOf(id, at, at))
        db.execSQL("INSERT INTO frames (video_id, frame_no, t_s, path) VALUES (?, 1, 0.0, ?)", arrayOf(id, "$id/frames/000001.jpg"))
        val frame = number("SELECT last_insert_rowid()")
        db.execSQL("INSERT INTO scene_records (frame_id, objects, caption, source) VALUES (?, '[]', 'a mug', 'A')", arrayOf(frame))
        VideoVectors.put(db, "image_vec", frame, unit(512))
        db.execSQL("INSERT INTO video_texts (video_id, source, ref_id, start_s, end_s, text) VALUES (?, 'caption', ?, 0, 0, ?)", arrayOf(id, frame, "a mug $id"))
        VideoVectors.put(db, "text_vec", number("SELECT last_insert_rowid()"), unit(384))
        db.execSQL(
            "INSERT INTO object_sightings (label, frame_id, video_id, seen_at, embedding) VALUES ('mug', ?, ?, ?, ?)",
            arrayOf(frame, id, at, VideoVectors.toBlob(unit(512))),
        )
        VideoLatest.relink(db, "mug", VideoLatest.CROP_COSINE_MIN)
        return folder
    }

    private fun unit(size: Int) = FloatArray(size).also { it[0] = 1f }

    private fun number(sql: String): Long = db.query(sql).use { it.moveToFirst(); it.getLong(0) }

    private fun rows(table: String) = number("SELECT COUNT(*) FROM $table")

    private fun textsFound(word: String) = number("SELECT COUNT(*) FROM video_texts_fts WHERE video_texts_fts MATCH '$word'")

    @Test
    fun deleteLeavesNoRowsOrFilesAndTheOlderSightingIsLatestAgain() {
        val old = addVideo("older", "2026-12-01T10:00:00.000Z")
        val new = addVideo("newer", "2026-12-02T10:00:00.000Z")
        assertEquals(0L, number("SELECT is_latest FROM object_sightings WHERE video_id = 'older'"))

        assertTrue(repository.delete("newer"))

        for (table in listOf("videos", "jobs", "frames", "scene_records", "image_vec", "video_texts", "text_vec", "object_sightings")) {
            assertEquals(table, 1L, rows(table)) // only the older video's row is left
        }
        assertEquals(0L, textsFound("newer"))
        assertEquals(1L, textsFound("older"))
        assertEquals(1L, number("SELECT COUNT(*) FROM object_sightings WHERE video_id = 'older' AND is_latest = 1 AND superseded_by IS NULL"))
        assertFalse(new.exists())
        assertTrue(old.exists())
    }

    @Test
    fun aVideoWhoseJobIsRunningIsNotDeleted() {
        val folder = addVideo("busy", "2026-12-01T10:00:00.000Z")
        db.execSQL("UPDATE jobs SET status = 'running'")

        assertFalse(repository.delete("busy"))

        assertEquals(1L, rows("videos"))
        assertEquals(1L, rows("object_sightings"))
        assertTrue(folder.exists())
    }
}
