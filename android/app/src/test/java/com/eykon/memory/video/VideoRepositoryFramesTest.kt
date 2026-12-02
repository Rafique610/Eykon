package com.eykon.memory.video

import android.app.Application
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class VideoRepositoryFramesTest {

    private lateinit var helper: SupportSQLiteOpenHelper
    private lateinit var repository: VideoRepository

    @Before
    fun setUp() {
        val config = SupportSQLiteOpenHelper.Configuration.builder(RuntimeEnvironment.getApplication())
            .name(null)
            .callback(object : SupportSQLiteOpenHelper.Callback(1) {
                override fun onCreate(db: SupportSQLiteDatabase) = VideoSchema.create(db)
                override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
            })
            .build()
        helper = FrameworkSQLiteOpenHelperFactory().create(config)
        val db = helper.writableDatabase
        repository = VideoRepository { db }
        db.execSQL(
            "INSERT INTO videos (video_id, file_path, recorded_at, created_at, duration_s, status) " +
                "VALUES ('v1', '/tmp/videos/v1/v1.mp4', '2026-11-30T10:00:00Z', '2026-11-30T10:00:00Z', 12.5, 'ready')",
        )
        db.execSQL(
            "INSERT INTO frames (id, video_id, frame_no, t_s, path, kept, drop_reason) " +
                "VALUES (1, 'v1', 1, 0.0, 'v1/frames/000001.jpg', 1, NULL)",
        )
        db.execSQL(
            "INSERT INTO frames (id, video_id, frame_no, t_s, path, kept, drop_reason) " +
                "VALUES (2, 'v1', 2, 0.33, 'v1/frames/000002.jpg', 0, 'dark')",
        )
        db.execSQL(
            "INSERT INTO frames (id, video_id, frame_no, t_s, path, kept, drop_reason) " +
                "VALUES (3, 'v1', 3, 1.0, 'v1/frames/000003.jpg', 1, NULL)",
        )
        db.execSQL(
            "INSERT INTO scene_records (frame_id, objects, people, caption, source) " +
                "VALUES (1, '[]', 0, 'A room', 'A')",
        )
        db.execSQL(
            "INSERT INTO scene_records (frame_id, objects, people, caption, source) " +
                "VALUES (3, '[]', 0, 'A cat on a sofa', 'A')",
        )
    }

    @After
    fun tearDown() {
        helper.close()
    }

    @Test
    fun framesOf_returnsEveryFrameInTimeOrderWithCountsAndCaptions() {
        val result = repository.framesOf("v1")

        assertEquals(3, result.decoded)
        assertEquals(2, result.kept)
        assertEquals(listOf(0.0, 0.33, 1.0), result.frames.map { it.tS })
        assertEquals(listOf(true, false, true), result.frames.map { it.kept })
        assertEquals("dark", result.frames[1].dropReason)
        assertEquals("v1/frames/000002.jpg", result.frames[1].path)
        assertEquals("A room", result.frames[0].caption)
        assertEquals("A cat on a sofa", result.frames[2].caption)
    }
}
