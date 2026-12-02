package io.github.smilingjey.onebeep.timers

import kotlin.math.pow

enum class TimerStatus { PENDING, FIRED, MISSED }

data class TimerEntry(
    val id: Long,
    val triggerAt: Long,
    val comment: String,
    val soundUri: String,
    val status: TimerStatus = TimerStatus.PENDING,
    val completedAt: Long? = null,
    val volumePercent: Int = SignalVolume.DEFAULT_PERCENT,
    val vibrationEnabled: Boolean = false,
    val periodMs: Long? = null,
    val lastTriggerAt: Long? = null,
)

data class TimerOccurrence(val timer: TimerEntry, val triggerAt: Long = timer.triggerAt, val status: TimerStatus = timer.status)

data class TimerDefaults(val volumePercent: Int = SignalVolume.DEFAULT_PERCENT, val vibrationEnabled: Boolean = false)

data class SoundChoice(val uri: String, val title: String)

object SignalVolume {
    const val DEFAULT_PERCENT = 100

    fun validate(percent: Int) {
        require(percent in 0..100) { "Громкость должна быть от 0 до 100%" }
    }

    fun gain(percent: Int): Float {
        validate(percent)
        return if (percent == 0) 0f else 10.0.pow((percent - 100) / 50.0).toFloat()
    }
}

interface SignalPlayer {
    /** Returns false when all sound candidates failed; interruption must release playback. */
    fun play(soundUri: String, volumePercent: Int): Boolean
}

object TimerDuration {
    const val MINIMUM_MILLIS = 5_000L
    const val MAXIMUM_MILLIS = 3_599_999_000L

    fun format(milliseconds: Long): String {
        val seconds = milliseconds / 1000
        return "%03d:%02d:%02d".format(java.util.Locale.ROOT, seconds / 3600, seconds / 60 % 60, seconds % 60)
    }

    fun milliseconds(hours: String, minutes: String, seconds: String): Long {
        val h = hours.toIntOrNull()
        val m = minutes.toIntOrNull()
        val s = seconds.toIntOrNull()
        require(h != null && h in 0..999 && m != null && m in 0..59 && s != null && s in 0..59) {
            "Часы: 000–999, минуты и секунды: 00–59"
        }
        val result = (h * 3600L + m * 60L + s) * 1000L
        require(result >= MINIMUM_MILLIS) { "Минимальное время — 5 секунд" }
        return result
    }
}

interface TimerStore {
    fun all(): List<TimerEntry>
    fun find(id: Long): TimerEntry?
    fun insert(triggerAt: Long, comment: String, soundUri: String, volumePercent: Int, vibrationEnabled: Boolean, periodMs: Long?): TimerEntry
    fun defaults(): TimerDefaults
    fun rememberDefaults(defaults: TimerDefaults)
    fun complete(id: Long, status: TimerStatus, completedAt: Long): Boolean
    /** Moves one periodic occurrence; a null firedAt skips without replacing the last delivery. */
    fun advance(timer: TimerEntry, nextTriggerAt: Long, firedAt: Long?): Boolean
    fun delete(id: Long)
}

interface TimerScheduler {
    fun canSchedule(): Boolean
    fun schedule(timer: TimerEntry)
    fun restore(timer: TimerEntry, force: Boolean)
    fun cancel(id: Long)
}

class ExactAlarmAccessRequired : IllegalStateException("Разрешите точные сигналы в настройках Android")
