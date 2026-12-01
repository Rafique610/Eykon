package com.eykon.memory.video

import androidx.sqlite.db.SupportSQLiteDatabase

/**
 * Video memory tables. Same table and column names as the laptop's
 * src/video_memory/schema.py, which is the shared design for both sides.
 * One difference: the phone's SQLite has no FTS5, so the keyword index is fts4.
 */
object VideoSchema {

    val TABLES = listOf(
        "videos", "frames", "audio_segments", "transcript_chunks", "scene_records",
        "video_texts", "video_texts_fts", "audio_windows", "image_vec", "text_vec", "audio_vec", "jobs", "object_sightings",
    )

    private val STATEMENTS = listOf(
        """
        CREATE TABLE IF NOT EXISTS videos (
          video_id    TEXT PRIMARY KEY,
          file_path   TEXT NOT NULL,
          recorded_at TEXT NOT NULL,
          duration_s  REAL NOT NULL DEFAULT 0,
          lat REAL, lon REAL,
          status      TEXT NOT NULL DEFAULT 'processing' CHECK (status IN ('processing', 'ready', 'failed')),
          created_at  TEXT NOT NULL,
          content_hash TEXT,
          source_uri   TEXT,
          display_name TEXT
        )
        """,
        "CREATE INDEX IF NOT EXISTS videos_content_hash ON videos(content_hash)",
        """
        CREATE TABLE IF NOT EXISTS frames (
          id          INTEGER PRIMARY KEY,
          video_id    TEXT NOT NULL REFERENCES videos(video_id) ON DELETE CASCADE,
          frame_no    INTEGER NOT NULL,
          t_s         REAL NOT NULL,
          path        TEXT NOT NULL,
          phash       TEXT,
          kept        INTEGER NOT NULL DEFAULT 1,
          drop_reason TEXT,
          brightness  REAL,
          sharpness   REAL,
          UNIQUE (video_id, frame_no)
        )
        """,
        """
        CREATE TABLE IF NOT EXISTS audio_segments (
          id INTEGER PRIMARY KEY,
          video_id TEXT NOT NULL REFERENCES videos(video_id) ON DELETE CASCADE,
          start_s REAL NOT NULL, end_s REAL NOT NULL,
          is_speech INTEGER NOT NULL, loudness_db REAL NOT NULL
        )
        """,
        """
        CREATE TABLE IF NOT EXISTS transcript_chunks (
          id INTEGER PRIMARY KEY,
          video_id TEXT NOT NULL REFERENCES videos(video_id) ON DELETE CASCADE,
          start_s REAL NOT NULL, end_s REAL NOT NULL,
          language TEXT, speaker TEXT, confidence REAL, text TEXT NOT NULL,
          word_starts TEXT
        )
        """,
        """
        CREATE TABLE IF NOT EXISTS scene_records (
          frame_id INTEGER PRIMARY KEY REFERENCES frames(id) ON DELETE CASCADE,
          objects TEXT NOT NULL,
          action TEXT, place TEXT, people INTEGER NOT NULL DEFAULT 0,
          caption TEXT NOT NULL,
          source TEXT NOT NULL CHECK (source IN ('A', 'B', 'C'))
        )
        """,
        """
        CREATE TABLE IF NOT EXISTS video_texts (
          id INTEGER PRIMARY KEY,
          video_id TEXT NOT NULL REFERENCES videos(video_id) ON DELETE CASCADE,
          source TEXT NOT NULL CHECK (source IN ('caption', 'transcript')),
          ref_id INTEGER NOT NULL,
          start_s REAL NOT NULL, end_s REAL NOT NULL,
          text TEXT NOT NULL
        )
        """,
        "CREATE VIRTUAL TABLE IF NOT EXISTS video_texts_fts USING fts4(text, content=`video_texts`)",
        // fts4 sync triggers. The ('delete', ...) insert used with FTS5 is not valid in fts4:
        // rows are removed with a plain DELETE before the content row changes.
        """
        CREATE TRIGGER IF NOT EXISTS video_texts_fts_ai AFTER INSERT ON video_texts BEGIN
          INSERT INTO video_texts_fts(docid, text) VALUES (new.id, new.text);
        END
        """,
        """
        CREATE TRIGGER IF NOT EXISTS video_texts_fts_bd BEFORE DELETE ON video_texts BEGIN
          DELETE FROM video_texts_fts WHERE docid = old.id;
        END
        """,
        """
        CREATE TRIGGER IF NOT EXISTS video_texts_fts_bu BEFORE UPDATE ON video_texts BEGIN
          DELETE FROM video_texts_fts WHERE docid = old.id;
        END
        """,
        """
        CREATE TRIGGER IF NOT EXISTS video_texts_fts_au AFTER UPDATE ON video_texts BEGIN
          INSERT INTO video_texts_fts(docid, text) VALUES (new.id, new.text);
        END
        """,
        """
        CREATE TABLE IF NOT EXISTS audio_windows (
          id INTEGER PRIMARY KEY,
          video_id TEXT NOT NULL REFERENCES videos(video_id) ON DELETE CASCADE,
          start_s REAL NOT NULL, end_s REAL NOT NULL
        )
        """,
        "CREATE TABLE IF NOT EXISTS image_vec (frame_id INTEGER PRIMARY KEY REFERENCES frames(id) ON DELETE CASCADE, embedding BLOB NOT NULL)",
        "CREATE TABLE IF NOT EXISTS text_vec (text_id INTEGER PRIMARY KEY REFERENCES video_texts(id) ON DELETE CASCADE, embedding BLOB NOT NULL)",
        "CREATE TABLE IF NOT EXISTS audio_vec (window_id INTEGER PRIMARY KEY REFERENCES audio_windows(id) ON DELETE CASCADE, embedding BLOB NOT NULL)",
        // One row each time an object is seen. The newest sighting of the same object is the latest;
        // the one it replaces keeps its row and says which sighting replaced it.
        """
        CREATE TABLE IF NOT EXISTS object_sightings (
          id            INTEGER PRIMARY KEY,
          label         TEXT NOT NULL,
          frame_id      INTEGER NOT NULL REFERENCES frames(id) ON DELETE CASCADE,
          video_id      TEXT NOT NULL REFERENCES videos(video_id) ON DELETE CASCADE,
          seen_at       TEXT NOT NULL,
          place         TEXT,
          embedding     BLOB NOT NULL,
          is_latest     INTEGER NOT NULL DEFAULT 1,
          superseded_by INTEGER
        )
        """,
        "CREATE INDEX IF NOT EXISTS object_sightings_label ON object_sightings(label, is_latest)",
        // One job per video. `stage` is the last stage that finished ('' at first).
        """
        CREATE TABLE IF NOT EXISTS jobs (
          id INTEGER PRIMARY KEY,
          video_id TEXT NOT NULL REFERENCES videos(video_id) ON DELETE CASCADE,
          status TEXT NOT NULL DEFAULT 'queued' CHECK (status IN ('queued', 'running', 'done', 'failed')),
          stage TEXT NOT NULL DEFAULT '',
          attempts INTEGER NOT NULL DEFAULT 0,
          error TEXT,
          created_at TEXT NOT NULL, updated_at TEXT NOT NULL
        )
        """,
    )

    /** Idempotent: safe to run on every open. */
    fun create(db: SupportSQLiteDatabase) {
        addNewColumnsToOldDatabases(db)
        STATEMENTS.forEach { db.execSQL(it.trimIndent()) }
    }

    /**
     * Databases made before a `videos` column existed get it added (last, in the CREATE TABLE's order), before any index on it is made.
     * EYKO-71 content_hash: videos saved earlier keep a NULL hash, so they are never reported as duplicates.
     * EYKO-126 source_uri, display_name: NULL for videos saved earlier, which keep reading their copy at file_path.
     */
    private fun addNewColumnsToOldDatabases(db: SupportSQLiteDatabase) {
        val hasVideos = db.query("SELECT 1 FROM sqlite_master WHERE type = 'table' AND name = 'videos'").use { it.moveToFirst() }
        if (!hasVideos) return
        val columns = db.query("PRAGMA table_info(videos)").use { cursor -> buildSet { while (cursor.moveToNext()) add(cursor.getString(1)) } }
        for (column in listOf("content_hash", "source_uri", "display_name")) {
            if (column !in columns) db.execSQL("ALTER TABLE videos ADD COLUMN $column TEXT")
        }
        // EYKO-73: what the filter measured on each frame; NULL for frames filtered before this existed.
        val frameColumns = db.query("PRAGMA table_info(frames)").use { cursor -> buildSet { while (cursor.moveToNext()) add(cursor.getString(1)) } }
        if (frameColumns.isNotEmpty()) for (column in listOf("brightness", "sharpness")) {
            if (column !in frameColumns) db.execSQL("ALTER TABLE frames ADD COLUMN $column REAL")
        }
        // EYKO-178: each transcript word's start second, comma-separated, so a quote shows when its words were said;
        // NULL for chunks written before this (VideoPipeline.VERSION 7 writes them again).
        val chunkColumns = db.query("PRAGMA table_info(transcript_chunks)").use { cursor -> buildSet { while (cursor.moveToNext()) add(cursor.getString(1)) } }
        if (chunkColumns.isNotEmpty() && "word_starts" !in chunkColumns) db.execSQL("ALTER TABLE transcript_chunks ADD COLUMN word_starts TEXT")
    }
}
