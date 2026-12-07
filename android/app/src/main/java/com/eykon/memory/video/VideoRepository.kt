package com.eykon.memory.video

import android.database.Cursor
import androidx.sqlite.db.SupportSQLiteDatabase
import java.io.File

data class Video(
    val videoId: String,
    val filePath: String,
    val recordedAt: String,
    val createdAt: String,
    val durationS: Double = 0.0,
    val lat: Double? = null,
    val lon: Double? = null,
    val status: String = "processing",
    /** SHA-256 of the copied file (EYKO-71); null for videos saved before the column existed. */
    val contentHash: String? = null,
    /** EYKO-126: the gallery file the stages read (no copy is made); null when [filePath] holds a copy. */
    val sourceUri: String? = null,
    /** EYKO-126: the file's name in the gallery, for the screen and the notification; null for older videos. */
    val displayName: String? = null,
)

/** A video with its newest job and real counts of what is stored for it. */
data class VideoWithJob(
    val video: Video,
    val jobStatus: String?,
    val jobStage: String,
    val jobAttempts: Int,
    val jobError: String?,
    val jobId: Long? = null,
    val keptFrames: Int = 0,
    val speechSegments: Int = 0,
    val transcriptChunks: Int = 0,
)

/** One decoded frame, with the scene stage's caption, action and place when it kept one. */
data class VideoFrame(
    val frameId: Long,
    val tS: Double,
    val kept: Boolean,
    val dropReason: String?,
    /** Relative to the videos folder, as stored in the database. */
    val path: String,
    val caption: String? = null,
    val action: String? = null,
    val place: String? = null,
)

/** Every decoded frame of one video, oldest first, and the counts the detail sheet shows. */
data class VideoFrames(
    val decoded: Int,
    val kept: Int,
    val frames: List<VideoFrame>,
)

/** The newest sighting of one object (EYKO-135): when and where, and the frame that shows it. */
data class LastSeen(
    val sightingId: Long,
    val label: String,
    /** UTC, as the latest stage stored it. */
    val seenAt: String,
    val place: String?,
    /** The frame picture's full path. */
    val framePath: String,
    /** Its second in the video. */
    val tS: Double,
)

/** Plain SQL with ? parameters over the app's database, like the laptop's repository.py. */
class VideoRepository(private val db: () -> SupportSQLiteDatabase) {

    fun insert(video: Video) {
        db().execSQL(
            "INSERT INTO videos (video_id, file_path, recorded_at, created_at, duration_s, lat, lon, status, content_hash, source_uri, display_name) " +
                "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
            arrayOf(
                video.videoId, video.filePath, video.recordedAt, video.createdAt,
                video.durationS, video.lat, video.lon, video.status, video.contentHash, video.sourceUri, video.displayName,
            ),
        )
    }

    /** The oldest saved video with exactly these bytes, or null. */
    fun findByHash(contentHash: String): Video? =
        db().query("SELECT $COLUMNS FROM videos WHERE content_hash = ? ORDER BY created_at LIMIT 1", arrayOf(contentHash)).use { cursor ->
            if (cursor.moveToFirst()) cursor.toVideo() else null
        }

    fun get(videoId: String): Video? =
        db().query("SELECT $COLUMNS FROM videos WHERE video_id = ?", arrayOf(videoId)).use { cursor ->
            if (cursor.moveToFirst()) cursor.toVideo() else null
        }

    fun list(): List<Video> =
        db().query("SELECT $COLUMNS FROM videos ORDER BY created_at DESC").use { cursor ->
            buildList { while (cursor.moveToNext()) add(cursor.toVideo()) }
        }

    /** Every saved video, for the list's heading (the list itself shows only the newest [listWithJobs] limit). */
    fun count(): Int = db().query("SELECT COUNT(*) FROM videos").use { if (it.moveToFirst()) it.getInt(0) else 0 }

    /** The newest [limit] videos, each with its job (the newest one) and counts, for the list on screen. */
    fun listWithJobs(limit: Int = 20): List<VideoWithJob> =
        db().query(
            "SELECT ${COLUMNS.split(", ").joinToString { "v.$it" }}, j.status, j.stage, j.attempts, j.error, j.id, " +
                "(SELECT COUNT(*) FROM frames f WHERE f.video_id = v.video_id AND f.kept = 1), " +
                "(SELECT COUNT(*) FROM audio_segments a WHERE a.video_id = v.video_id AND a.is_speech = 1), " +
                "(SELECT COUNT(*) FROM transcript_chunks c WHERE c.video_id = v.video_id) " +
                "FROM videos v LEFT JOIN jobs j ON j.id = (SELECT MAX(id) FROM jobs WHERE video_id = v.video_id) " +
                "ORDER BY v.created_at DESC LIMIT ?",
            arrayOf(limit),
        ).use { cursor ->
            buildList {
                while (cursor.moveToNext()) {
                    add(
                        VideoWithJob(
                            video = cursor.toVideo(),
                            // the video's eleven columns come first (0 to 10), then the job's
                            jobStatus = if (cursor.isNull(11)) null else cursor.getString(11),
                            jobStage = if (cursor.isNull(12)) "" else cursor.getString(12),
                            jobAttempts = if (cursor.isNull(13)) 0 else cursor.getInt(13),
                            jobError = if (cursor.isNull(14)) null else cursor.getString(14),
                            jobId = if (cursor.isNull(15)) null else cursor.getLong(15),
                            keptFrames = cursor.getInt(16),
                            speechSegments = cursor.getInt(17),
                            transcriptChunks = cursor.getInt(18),
                        ),
                    )
                }
            }
        }

    /**
     * Every decoded frame of one video, oldest first, with the caption the scene stage stored for kept frames.
     * Dropped frames have no scene record and, since EYKO-59, no picture file; they keep their second and reason.
     */
    fun framesOf(videoId: String): VideoFrames {
        val (decoded, kept) = db().query(
            "SELECT COUNT(*), COALESCE(SUM(kept), 0) FROM frames WHERE video_id = ?",
            arrayOf(videoId),
        ).use { cursor ->
            if (cursor.moveToFirst()) cursor.getInt(0) to cursor.getInt(1) else 0 to 0
        }
        val frames = db().query(
            "SELECT f.id, f.t_s, f.kept, f.drop_reason, f.path, s.caption, s.action, s.place " +
                "FROM frames f LEFT JOIN scene_records s ON s.frame_id = f.id " +
                "WHERE f.video_id = ? ORDER BY f.t_s",
            arrayOf(videoId),
        ).use { cursor ->
            buildList {
                while (cursor.moveToNext()) {
                    add(
                        VideoFrame(
                            frameId = cursor.getLong(0),
                            tS = cursor.getDouble(1),
                            kept = cursor.getInt(2) != 0,
                            dropReason = if (cursor.isNull(3)) null else cursor.getString(3),
                            path = cursor.getString(4),
                            caption = if (cursor.isNull(5)) null else cursor.getString(5),
                            action = if (cursor.isNull(6)) null else cursor.getString(6),
                            place = if (cursor.isNull(7)) null else cursor.getString(7),
                        ),
                    )
                }
            }
        }
        return VideoFrames(decoded = decoded, kept = kept, frames = frames)
    }

    /**
     * EYKO-135: one row per object, its latest sighting, from ready videos. The things a person carries
     * ([VideoScene.PERSONAL]) come first, then the rest; newest first inside each group.
     */
    fun lastSeen(): List<LastSeen> =
        db().query(
            "SELECT s.id, s.label, s.seen_at, s.place, v.file_path, f.path, f.t_s FROM object_sightings s " +
                "JOIN frames f ON f.id = s.frame_id JOIN videos v ON v.video_id = s.video_id " +
                "WHERE s.is_latest = 1 AND v.status = 'ready' ORDER BY s.seen_at DESC, s.id DESC",
        ).use { cursor ->
            buildList {
                while (cursor.moveToNext()) {
                    // frame paths are stored relative to the videos folder, two levels above the video file
                    val videosDir = File(cursor.getString(4)).parentFile?.parentFile
                    add(
                        LastSeen(
                            sightingId = cursor.getLong(0),
                            label = cursor.getString(1),
                            seenAt = cursor.getString(2),
                            place = if (cursor.isNull(3)) null else cursor.getString(3),
                            framePath = File(videosDir, cursor.getString(5)).path,
                            tS = cursor.getDouble(6),
                        ),
                    )
                }
            }
        }.sortedBy { it.label !in VideoScene.PERSONAL } // stable: time order stays inside each group

    /**
     * EYKO-66: delete one video with everything found in it. False, and nothing changes, while its job is running.
     * The rows go first, in one transaction: sightings (older ones this video had replaced become the latest again),
     * then the videos row, which takes the rest by cascade. Then the app's own folder for the video and the search
     * files. The person's gallery file is never touched.
     */
    fun delete(videoId: String): Boolean {
        val video = get(videoId) ?: return true
        val deleted = transaction {
            val running = db().query("SELECT 1 FROM jobs WHERE video_id = ? AND status = 'running'", arrayOf(videoId)).use { it.moveToFirst() }
            if (!running) {
                VideoLatest.forget(db(), videoId)
                db().execSQL("DELETE FROM videos WHERE video_id = ?", arrayOf(videoId))
            }
            !running
        }
        if (!deleted) return false
        File(video.filePath).parentFile?.takeIf { it.name == videoId }?.deleteRecursively()
        // ADR 0001: any delete that reaches vectors, by cascade too, must drop the search copy
        listOf("image_vec", "text_vec", "audio_vec").forEach { VideoVectors.forget(db(), it) }
        return true
    }

    /** Run several writes as one: all of them happen, or none. */
    fun <T> transaction(block: () -> T): T {
        val database = db()
        database.beginTransaction()
        try {
            return block().also { database.setTransactionSuccessful() }
        } finally {
            database.endTransaction()
        }
    }

    private fun Cursor.toVideo() = Video(
        videoId = getString(0),
        filePath = getString(1),
        recordedAt = getString(2),
        createdAt = getString(3),
        durationS = getDouble(4),
        lat = if (isNull(5)) null else getDouble(5),
        lon = if (isNull(6)) null else getDouble(6),
        status = getString(7),
        contentHash = if (isNull(8)) null else getString(8),
        sourceUri = if (isNull(9)) null else getString(9),
        displayName = if (isNull(10)) null else getString(10),
    )

    private companion object {
        const val COLUMNS = "video_id, file_path, recorded_at, created_at, duration_s, lat, lon, status, content_hash, source_uri, display_name"
    }
}
