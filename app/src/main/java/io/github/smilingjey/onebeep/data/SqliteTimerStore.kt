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
import io.github.smilingjey.onebeep.timers.TimerDefaults

class SqliteTimerStore(context: Context) : SQLiteOpenHelper(context, "one-beep.db", null, 4), TimerStore {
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
        addVibrationColumns(db)
        addPeriodColumns(db)
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        check(oldVersion in 1..3 && newVersion == 4) { "Unsupported database upgrade: $oldVersion to $newVersion" }
        if (oldVersion == 1) {
            db.execSQL("ALTER TABLE timers ADD COLUMN volume_percent INTEGER NOT NULL DEFAULT 100 CHECK(volume_percent BETWEEN 0 AND 100)")
            createSettings(db)
        }
        if (oldVersion < 3) addVibrationColumns(db)
        addPeriodColumns(db)
    }

    private fun addPeriodColumns(db: SQLiteDatabase) {
        db.execSQL("ALTER TABLE timers ADD COLUMN period_ms INTEGER CHECK(period_ms BETWEEN 5000 AND 3599999000)")
        db.execSQL("ALTER TABLE timers ADD COLUMN last_trigger_at INTEGER")
    }

    private fun createSettings(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE timer_settings (id INTEGER PRIMARY KEY CHECK(id = 1), last_volume_percent INTEGER NOT NULL CHECK(last_volume_percent BETWEEN 0 AND 100))")
        db.execSQL("INSERT INTO timer_settings (id, last_volume_percent) VALUES (1, 100)")
    }

    private fun addVibrationColumns(db: SQLiteDatabase) {
        db.execSQL("ALTER TABLE timers ADD COLUMN vibration_enabled INTEGER NOT NULL DEFAULT 0 CHECK(vibration_enabled IN (0, 1))")
        db.execSQL("ALTER TABLE timer_settings ADD COLUMN last_vibration_enabled INTEGER NOT NULL DEFAULT 0 CHECK(last_vibration_enabled IN (0, 1))")
    }

    override fun defaults(): TimerDefaults = readableDatabase.rawQuery(
        "SELECT last_volume_percent, last_vibration_enabled FROM timer_settings WHERE id = 1", null,
    ).use { cursor ->
        check(cursor.moveToFirst()) { "Missing timer settings" }
        TimerDefaults(cursor.getInt(0).also(SignalVolume::validate), cursor.getInt(1) != 0)
    }

    override fun rememberDefaults(defaults: TimerDefaults) {
        SignalVolume.validate(defaults.volumePercent)
        val values = ContentValues().apply {
            put("last_volume_percent", defaults.volumePercent)
            put("last_vibration_enabled", defaults.vibrationEnabled)
        }
        check(writableDatabase.update("timer_settings", values, "id = 1", null) == 1) { "Missing timer settings" }
    }

    override fun all(): List<TimerEntry> = readableDatabase.query(
        "timers", null, null, null, null, null, "trigger_at DESC, id DESC",
    ).use { cursor -> buildList { while (cursor.moveToNext()) add(cursor.toTimer()) } }

    override fun find(id: Long): TimerEntry? = readableDatabase.query(
        "timers", null, "id = ?", arrayOf(id.toString()), null, null, null,
    ).use { cursor -> if (cursor.moveToFirst()) cursor.toTimer() else null }

    override fun insert(triggerAt: Long, comment: String, soundUri: String, volumePercent: Int, vibrationEnabled: Boolean, periodMs: Long?): TimerEntry {
        SignalVolume.validate(volumePercent)
        val values = ContentValues().apply {
            put("trigger_at", triggerAt)
            put("comment", comment)
            put("sound_uri", soundUri)
            put("volume_percent", volumePercent)
            put("vibration_enabled", vibrationEnabled)
            put("period_ms", periodMs)
            put("status", TimerStatus.PENDING.name)
        }
        val id = writableDatabase.insertOrThrow("timers", null, values)
        return TimerEntry(id, triggerAt, comment, soundUri, volumePercent = volumePercent, vibrationEnabled = vibrationEnabled, periodMs = periodMs)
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

    override fun advance(timer: TimerEntry, nextTriggerAt: Long, firedAt: Long?): Boolean {
        val values = ContentValues().apply {
            put("trigger_at", nextTriggerAt)
            if (firedAt != null) {
                put("last_trigger_at", timer.triggerAt)
                put("completed_at", firedAt)
            }
        }
        return writableDatabase.update(
            "timers", values, "id = ? AND status = ? AND trigger_at = ? AND period_ms IS NOT NULL",
            arrayOf(timer.id.toString(), TimerStatus.PENDING.name, timer.triggerAt.toString()),
        ) == 1
    }

    private fun Cursor.toTimer() = TimerEntry(
        id = getLong(getColumnIndexOrThrow("id")),
        triggerAt = getLong(getColumnIndexOrThrow("trigger_at")),
        comment = getString(getColumnIndexOrThrow("comment")),
        soundUri = getString(getColumnIndexOrThrow("sound_uri")),
        volumePercent = getInt(getColumnIndexOrThrow("volume_percent")),
        vibrationEnabled = getInt(getColumnIndexOrThrow("vibration_enabled")) != 0,
        status = TimerStatus.valueOf(getString(getColumnIndexOrThrow("status"))),
        completedAt = getColumnIndexOrThrow("completed_at").let { if (isNull(it)) null else getLong(it) },
        periodMs = getColumnIndexOrThrow("period_ms").let { if (isNull(it)) null else getLong(it) },
        lastTriggerAt = getColumnIndexOrThrow("last_trigger_at").let { if (isNull(it)) null else getLong(it) },
    )
}
