package io.github.smilingjey.onebeep.data

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import io.github.smilingjey.onebeep.timers.TimerEntry
import io.github.smilingjey.onebeep.timers.TimerStatus
import io.github.smilingjey.onebeep.timers.TimerStore
import io.github.smilingjey.onebeep.timers.SignalVolume

class SqliteTimerStore(context: Context) : SQLiteOpenHelper(context, "one-beep.db", null, 2), TimerStore {
    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """CREATE TABLE timers (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                trigger_at INTEGER NOT NULL,
                comment TEXT NOT NULL,
                sound_uri TEXT NOT NULL,
                volume_percent INTEGER NOT NULL DEFAULT 100 CHECK(volume_percent BETWEEN 0 AND 100),
                status TEXT NOT NULL DEFAULT 'PENDING',
                completed_at INTEGER
            )""".trimIndent(),
        )
        db.execSQL("CREATE INDEX timers_trigger ON timers(trigger_at DESC, id DESC)")
        createSettings(db)
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        check(oldVersion == 1 && newVersion == 2) { "Unsupported database upgrade: $oldVersion to $newVersion" }
        db.execSQL("ALTER TABLE timers ADD COLUMN volume_percent INTEGER NOT NULL DEFAULT 100 CHECK(volume_percent BETWEEN 0 AND 100)")
        createSettings(db)
    }

    private fun createSettings(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE timer_settings (id INTEGER PRIMARY KEY CHECK(id = 1), last_volume_percent INTEGER NOT NULL CHECK(last_volume_percent BETWEEN 0 AND 100))")
        db.execSQL("INSERT INTO timer_settings (id, last_volume_percent) VALUES (1, 100)")
    }

    override fun lastVolumePercent(): Int = readableDatabase.rawQuery(
        "SELECT last_volume_percent FROM timer_settings WHERE id = 1", null,
    ).use { cursor ->
        check(cursor.moveToFirst()) { "Missing timer settings" }
        cursor.getInt(0).also(SignalVolume::validate)
    }

    override fun rememberVolumePercent(volumePercent: Int) {
        SignalVolume.validate(volumePercent)
        val values = ContentValues().apply { put("last_volume_percent", volumePercent) }
        check(writableDatabase.update("timer_settings", values, "id = 1", null) == 1) { "Missing timer settings" }
    }

    override fun all(): List<TimerEntry> = readableDatabase.query(
        "timers", null, null, null, null, null, "trigger_at DESC, id DESC",
    ).use { cursor -> buildList { while (cursor.moveToNext()) add(cursor.toTimer()) } }

    override fun find(id: Long): TimerEntry? = readableDatabase.query(
        "timers", null, "id = ?", arrayOf(id.toString()), null, null, null,
    ).use { cursor -> if (cursor.moveToFirst()) cursor.toTimer() else null }

    override fun insert(triggerAt: Long, comment: String, soundUri: String, volumePercent: Int): TimerEntry {
        SignalVolume.validate(volumePercent)
        val values = ContentValues().apply {
            put("trigger_at", triggerAt)
            put("comment", comment)
            put("sound_uri", soundUri)
            put("volume_percent", volumePercent)
            put("status", TimerStatus.PENDING.name)
        }
        val id = writableDatabase.insertOrThrow("timers", null, values)
        return TimerEntry(id, triggerAt, comment, soundUri, volumePercent = volumePercent)
    }

    override fun complete(id: Long, status: TimerStatus, completedAt: Long): Boolean {
        val values = ContentValues().apply {
            put("status", status.name)
            put("completed_at", completedAt)
        }
        return writableDatabase.update(
            "timers", values, "id = ? AND status = ?", arrayOf(id.toString(), TimerStatus.PENDING.name),
        ) == 1
    }

    override fun delete(id: Long) {
        writableDatabase.delete("timers", "id = ?", arrayOf(id.toString()))
    }

    private fun Cursor.toTimer() = TimerEntry(
        id = getLong(getColumnIndexOrThrow("id")),
        triggerAt = getLong(getColumnIndexOrThrow("trigger_at")),
        comment = getString(getColumnIndexOrThrow("comment")),
        soundUri = getString(getColumnIndexOrThrow("sound_uri")),
        volumePercent = getInt(getColumnIndexOrThrow("volume_percent")),
        status = TimerStatus.valueOf(getString(getColumnIndexOrThrow("status"))),
        completedAt = getColumnIndexOrThrow("completed_at").let { if (isNull(it)) null else getLong(it) },
    )
}
