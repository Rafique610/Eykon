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
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class VideoRepositoryLastSeenTest {

    private lateinit var helper: SupportSQLiteOpenHelper
    private lateinit var db: SupportSQLiteDatabase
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
        db = helper.writableDatabase
        repository = VideoRepository { db }
    }

    @After
    fun tearDown() = helper.close()

    private fun video(id: String, status: String = "ready") {
        db.execSQL(
            "INSERT INTO videos (video_id, file_path, recorded_at, created_at, status) VALUES (?, ?, ?, ?, ?)",
            arrayOf(id, "/tmp/videos/$id/$id.mp4", "2026-12-01T10:00:00Z", "2026-12-01T10:00:00Z", status),
        )
    }

    private var frames = 0

    private fun sighting(id: Long, label: String, videoId: String, seenAt: String, latest: Boolean = true, place: String? = null) {
        frames++
        db.execSQL(
            "INSERT INTO frames (id, video_id, frame_no, t_s, path) VALUES (?, ?, ?, ?, ?)",
            arrayOf(frames, videoId, frames, 2.0, "$videoId/frames/$frames.jpg"),
        )
        db.execSQL(
            "INSERT INTO object_sightings (id, label, frame_id, video_id, seen_at, place, embedding, is_latest) VALUES (?, ?, ?, ?, ?, ?, ?, ?)",
            arrayOf(id, label, frames, videoId, seenAt, place, ByteArray(4), if (latest) 1 else 0),
        )
    }

    @Test
    fun anObjectSeenInTwoVideosShowsOnlyTheNewerSighting() {
        video("old")
        video("new")
        sighting(1, "keys", "old", "2026-12-01T10:00:02.000Z", latest = false, place = "a hallway")
        sighting(2, "keys", "new", "2026-12-02T10:00:02.000Z", place = "a kitchen")

        val only = repository.lastSeen().single()

        assertEquals(2L, only.sightingId)
        assertEquals("a kitchen", only.place)
        assertEquals(2.0, only.tS, 0.0)
        assertEquals(File("/tmp/videos/new/frames/2.jpg"), File(only.framePath))
    }

    @Test
    fun personalThingsComeFirstAndNewestFirstInsideEachGroup() {
        video("v")
        sighting(1, "keys", "v", "2026-12-01T10:00:01.000Z")
        sighting(2, "chair", "v", "2026-12-01T10:00:04.000Z")
        sighting(3, "wallet", "v", "2026-12-01T10:00:02.000Z")
        sighting(4, "laptop", "v", "2026-12-01T10:00:03.000Z")

        assertEquals(listOf("wallet", "keys", "chair", "laptop"), repository.lastSeen().map { it.label })
    }

    @Test
    fun aVideoThatIsNotReadyIsLeftOut() {
        video("busy", status = "processing")
        sighting(1, "keys", "busy", "2026-12-01T10:00:01.000Z")

        assertEquals(emptyList<LastSeen>(), repository.lastSeen())
    }
}
