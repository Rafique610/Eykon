package com.eykon.memory.data

import android.app.Application
import android.database.sqlite.SQLiteDatabase
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** EYKO-183: a database version change must never erase notes. Laptop run, real SQLite and Room through Robolectric. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class MemoryDatabaseMigrationTest {

    private val name = "eyko183_jvm.db"
    private val context get() = RuntimeEnvironment.getApplication()

    @Before
    fun setUp() { context.deleteDatabase(name) }

    @After
    fun tearDown() { context.deleteDatabase(name) }

    @Test
    fun notesSurviveReopening() = runBlocking {
        MemoryDatabase.build(context, name).run {
            memoryDao().insert(MemoryRecord(text = "keys on the shelf", timestamp = "2026-12-03T10:00:00"))
            close()
        }
        val again = MemoryDatabase.build(context, name)
        assertEquals(1, again.memoryDao().count())
        again.close()
    }

    @Test
    fun missingMigrationFailsWithoutErasingNotes() {
        // An older database (version 1) with one note, as a phone would have before a version bump.
        val path = context.getDatabasePath(name).apply { parentFile?.mkdirs() }
        SQLiteDatabase.openOrCreateDatabase(path, null).use { raw ->
            raw.execSQL("CREATE TABLE memories (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, text TEXT NOT NULL, embedding TEXT NOT NULL, timestamp TEXT NOT NULL, source_type TEXT NOT NULL DEFAULT 'text', metadata TEXT NOT NULL DEFAULT '{}')")
            raw.execSQL("INSERT INTO memories (text, embedding, timestamp) VALUES ('keys on the shelf', '', '2026-12-03T10:00:00')")
            raw.version = 1
        }

        val room = MemoryDatabase.build(context, name)
        try {
            room.openHelper.writableDatabase
            fail("opening without a Migration must fail, not drop the tables")
        } catch (e: IllegalStateException) {
            assertTrue(e.message.orEmpty(), e.message.orEmpty().contains("migration", ignoreCase = true))
        } finally {
            room.close()
        }

        SQLiteDatabase.openDatabase(path.path, null, SQLiteDatabase.OPEN_READONLY).use { raw ->
            raw.rawQuery("SELECT COUNT(*) FROM memories", null).use { it.moveToFirst(); assertEquals(1, it.getInt(0)) }
        }
    }
}
