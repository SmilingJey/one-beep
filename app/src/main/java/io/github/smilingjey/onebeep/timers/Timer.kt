package io.github.smilingjey.onebeep.timers

enum class TimerStatus { PENDING, FIRED, MISSED }

data class TimerEntry(
    val id: Long,
    val triggerAt: Long,
    val comment: String,
    val soundUri: String,
    val status: TimerStatus = TimerStatus.PENDING,
    val completedAt: Long? = null,
)

data class SoundChoice(val uri: String, val title: String)

object TimerDuration {
    const val MINIMUM_MILLIS = 5_000L
    const val MAXIMUM_MILLIS = 3_599_999_000L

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
    fun insert(triggerAt: Long, comment: String, soundUri: String): TimerEntry
    fun complete(id: Long, status: TimerStatus, completedAt: Long): Boolean
    fun delete(id: Long)
}

interface TimerScheduler {
    fun canSchedule(): Boolean
    fun schedule(timer: TimerEntry)
    fun restore(timer: TimerEntry, force: Boolean)
    fun cancel(id: Long)
}

class ExactAlarmAccessRequired : IllegalStateException("Разрешите точные сигналы в настройках Android")
