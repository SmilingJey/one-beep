package io.github.smilingjey.onebeep.timers

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test

class TimerCoordinatorTest {
    private var time = 1_000_000L
    private val store = MemoryStore()
    private val scheduler = FakeScheduler()
    private val timers = TimerCoordinator(store, scheduler, now = { time })

    @Test
    fun `validates interval boundaries and rejects zero or malformed values`() {
        assertEquals(5000L, TimerDuration.milliseconds("000", "00", "05"))
        assertEquals(3_599_999_000L, TimerDuration.milliseconds("999", "59", "59"))
        for (values in listOf(listOf("0", "0", "0"), listOf("0", "0", "1"), listOf("0", "0", "4"), listOf("1", "60", "0"), listOf("-1", "0", "0"), listOf("x", "0", "1"))) {
            assertThrows(IllegalArgumentException::class.java) { TimerDuration.milliseconds(values[0], values[1], values[2]) }
        }
    }

    @Test
    fun `newest future moments are first and each timer keeps its own sound`() {
        val first = timers.add(10_000, "Чай\nготов", "sound-a")
        val later = timers.add(20_000, "", "sound-b")
        val sameMoment = timers.add(20_000, "второй", "sound-c")
        assertEquals(listOf(sameMoment.id, later.id, first.id), timers.list().map { it.timer.id })
        assertEquals("sound-a", store.find(first.id)?.soundUri)
        assertEquals("Чай готов", store.find(first.id)?.comment)
    }

    @Test
    fun `timer is delivered once and remains in history`() {
        val timer = timers.add(5000, "", "sound")
        time += 5000
        assertEquals(timer.id, timers.takeDue(timer.id)?.id)
        assertNull(timers.takeDue(timer.id))
        assertEquals(TimerStatus.FIRED, timers.list().single().status)
    }

    @Test
    fun `early callback does not consume timer`() {
        val timer = timers.add(10_000, "", "sound")
        assertNull(timers.takeDue(timer.id))
        assertEquals(TimerStatus.PENDING, store.find(timer.id)?.status)
        time += 10_000
        assertEquals(timer, timers.takeDue(timer.id))
    }

    @Test
    fun `deletion cancels delivery including a stale callback`() {
        val timer = timers.add(5000, "", "sound")
        timers.delete(timer.id)
        time += 5000
        assertNull(timers.takeDue(timer.id))
        assertFalse(scheduler.scheduled.containsKey(timer.id))
        assertEquals(emptyList<TimerEntry>(), timers.list())
    }

    @Test
    fun `failed scheduling rolls back the saved row`() {
        scheduler.fail = true
        assertThrows(IllegalStateException::class.java) { timers.add(5000, "", "sound") }
        assertEquals(emptyList<TimerEntry>(), timers.list())
        assertEquals(emptyMap<Long, TimerEntry>(), scheduler.scheduled)
    }

    @Test
    fun `missing exact alarm access does not save a timer`() {
        scheduler.allowed = false
        assertThrows(ExactAlarmAccessRequired::class.java) { timers.add(5000, "", "sound") }
        assertEquals(emptyList<TimerEntry>(), timers.list())
    }

    @Test
    fun `ordinary resume keeps armed timer while explicit recovery rearms it`() {
        timers.add(10_000, "", "sound")
        val calls = scheduler.scheduleCalls
        time += 1000
        timers.restore()
        assertEquals(calls, scheduler.scheduleCalls)
        timers.restore(force = true)
        assertEquals(calls + 1, scheduler.scheduleCalls)
    }

    @Test
    fun `boot restores future alarms and marks missed timers without delivering them`() {
        val missed = timers.add(5000, "", "sound")
        val future = timers.add(10_000, "", "sound")
        scheduler.scheduled.clear()
        time += 6000
        timers.restore(afterBoot = true)
        assertEquals(setOf(future.id), scheduler.scheduled.keys)
        assertEquals(TimerStatus.MISSED, store.find(missed.id)?.status)
        assertNull(timers.takeDue(missed.id))
        assertEquals(TimerStatus.PENDING, store.find(future.id)?.status)
    }

    @Test
    fun `volume belongs to each timer and last successful value survives history deletion and restore`() {
        assertEquals(100, timers.defaults().volumePercent)
        val quiet = timers.add(10_000, "", "sound", 25)
        val silent = timers.add(20_000, "", "sound", 0)
        timers.restore(force = true)
        assertEquals(25, scheduler.scheduled[quiet.id]?.volumePercent)
        assertEquals(0, scheduler.scheduled[silent.id]?.volumePercent)
        time += 10_000
        assertEquals(25, timers.takeDue(quiet.id)?.volumePercent)
        timers.delete(quiet.id)
        timers.delete(silent.id)
        assertEquals(0, TimerCoordinator(store, scheduler).defaults().volumePercent)
    }

    @Test
    fun `failed addition does not change volume default and settings failure cancels alarm`() {
        val existing = timers.add(10_000, "", "sound", 35)
        scheduler.fail = true
        assertThrows(IllegalStateException::class.java) { timers.add(5000, "", "sound", 75) }
        scheduler.fail = false
        store.failRemember = true
        assertThrows(IllegalStateException::class.java) { timers.add(5000, "", "sound", 90) }
        scheduler.allowed = false
        assertThrows(ExactAlarmAccessRequired::class.java) { timers.add(5000, "", "sound", 0) }
        assertEquals(35, timers.defaults().volumePercent)
        assertEquals(listOf(existing), timers.list().map { it.timer })
        assertEquals(setOf(existing.id), scheduler.scheduled.keys)
    }

    @Test
    fun `volume rejects invalid values and gives silent to full monotonically increasing gain`() {
        for (invalid in listOf(-1, 101)) {
            assertThrows(IllegalArgumentException::class.java) { timers.add(5000, "", "sound", invalid) }
            assertThrows(IllegalArgumentException::class.java) { SignalVolume.gain(invalid) }
        }
        assertEquals(emptyList<TimerEntry>(), timers.list())
        assertEquals(0f, SignalVolume.gain(0), 0f)
        assertEquals(1f, SignalVolume.gain(100), 0f)
        assertEquals(0.1f, SignalVolume.gain(50), 0.00001f)
        assertFalse((0..100).map(SignalVolume::gain).zipWithNext().any { (a, b) -> a >= b })
    }

    @Test
    fun `vibration is independent per timer and defaults survive deletion and reopening`() {
        assertEquals(TimerDefaults(100, false), timers.defaults())
        val on = timers.add(10_000, "", "sound", 0, true)
        assertEquals(TimerDefaults(0, true), timers.defaults())
        val off = timers.add(20_000, "", "sound", 50, false)
        timers.restore(force = true)
        assertEquals(true, scheduler.scheduled[on.id]?.vibrationEnabled)
        assertEquals(false, scheduler.scheduled[off.id]?.vibrationEnabled)
        time += 10_000
        assertEquals(true, timers.takeDue(on.id)?.vibrationEnabled)
        assertNull(timers.takeDue(on.id))
        timers.delete(on.id)
        timers.delete(off.id)
        assertEquals(TimerDefaults(50, false), TimerCoordinator(store, scheduler).defaults())
    }

    @Test
    fun `failed add preserves both default settings and rolls back scheduled vibration timer`() {
        val existing = timers.add(10_000, "", "sound", 25, true)
        scheduler.fail = true
        assertThrows(IllegalStateException::class.java) { timers.add(5000, "", "sound", 75, false) }
        scheduler.fail = false
        store.failRemember = true
        assertThrows(IllegalStateException::class.java) { timers.add(5000, "", "sound", 0, false) }
        assertEquals(TimerDefaults(25, true), timers.defaults())
        assertEquals(listOf(existing), timers.list().map { it.timer })
        assertEquals(setOf(existing.id), scheduler.scheduled.keys)
    }

    @Test
    fun `periodic timer keeps cadence and replaces last delivery without growing history`() {
        val timer = timers.add(10_000, "период", "sound", 25, true, repeating = true)
        assertEquals(10_000L, timer.periodMs)
        assertEquals(1, timers.list().size)
        time = timer.triggerAt + 250
        assertEquals(timer, timers.takeDue(timer.id, timer.triggerAt))
        val next = store.find(timer.id)!!
        assertEquals(timer.triggerAt + 10_000, next.triggerAt)
        assertEquals(timer.triggerAt, next.lastTriggerAt)
        assertEquals(time, next.completedAt)
        assertEquals(TimerStatus.PENDING, next.status)
        assertEquals(listOf(next.triggerAt, timer.triggerAt), timers.list().map { it.triggerAt })
        assertEquals(listOf(TimerStatus.PENDING, TimerStatus.FIRED), timers.list().map { it.status })
        assertEquals(25, scheduler.scheduled[timer.id]?.volumePercent)
        assertEquals(true, scheduler.scheduled[timer.id]?.vibrationEnabled)
        time = next.triggerAt
        timers.takeDue(timer.id, next.triggerAt)
        assertEquals(2, timers.list().size)
        assertEquals(next.triggerAt, timers.list().last().triggerAt)
        assertEquals(1, store.rows.size)
        assertEquals(TimerDefaults(25, true), timers.defaults())
    }

    @Test
    fun `late callback signals once skips elapsed periods and rejects stale callback even later`() {
        val timer = timers.add(5000, "", "sound", repeating = true)
        time = timer.triggerAt + 17_000
        assertEquals(timer, timers.takeDue(timer.id, timer.triggerAt))
        val next = store.find(timer.id)!!
        assertEquals(timer.triggerAt + 20_000, next.triggerAt)
        assertNull(timers.takeDue(timer.id, timer.triggerAt))
        time = next.triggerAt + 5000
        assertNull(timers.takeDue(timer.id, timer.triggerAt))
        assertNull(timers.takeDue(timer.id))
        assertEquals(next, store.find(timer.id))
        assertEquals(next, timers.takeDue(timer.id, next.triggerAt))
    }

    @Test
    fun `early periodic callback rearms same occurrence without adding history`() {
        val timer = timers.add(5000, "", "sound", repeating = true)
        assertNull(timers.takeDue(timer.id, timer.triggerAt))
        assertEquals(timer, store.find(timer.id))
        assertEquals(timer, scheduler.scheduled[timer.id])
        assertEquals(1, timers.list().size)
    }

    @Test
    fun `boot skips periodic gaps without fabricating a delivery and keeps prior history`() {
        val timer = timers.add(10_000, "", "sound", repeating = true)
        time = timer.triggerAt
        timers.takeDue(timer.id, timer.triggerAt)
        scheduler.scheduled.clear()
        time = timer.triggerAt + 100_000
        timers.restore(afterBoot = true)
        val restored = store.find(timer.id)!!
        assertEquals(time + 10_000, restored.triggerAt)
        assertEquals(timer.triggerAt, restored.lastTriggerAt)
        assertEquals(timer.triggerAt, restored.completedAt)
        assertEquals(restored, scheduler.scheduled[timer.id])
        assertNull(timers.takeDue(timer.id, timer.triggerAt + 10_000))
        assertEquals(2, timers.list().size)
    }

    @Test
    fun `explicit recovery before first signal skips a large gap without fake history`() {
        val timer = timers.add(5000, "", "sound", repeating = true)
        time += 10L * 365 * 24 * 60 * 60 * 1000
        timers.restore(force = true)
        val restored = store.find(timer.id)!!
        assertEquals(0, (restored.triggerAt - timer.triggerAt) % 5000)
        assertEquals(true, restored.triggerAt > time)
        assertNull(restored.lastTriggerAt)
        assertNull(restored.completedAt)
        assertEquals(1, timers.list().size)
    }

    @Test
    fun `future periodic restore and ordinary resume preserve armed occurrence`() {
        val timer = timers.add(10_000, "", "sound", repeating = true)
        val calls = scheduler.scheduleCalls
        time += 1000
        timers.restore()
        assertEquals(calls, scheduler.scheduleCalls)
        time = timer.triggerAt + 1
        timers.restore()
        assertEquals(timer, store.find(timer.id))
        assertEquals(calls, scheduler.scheduleCalls)
        time -= 5000
        timers.restore(afterBoot = true)
        assertEquals(timer, store.find(timer.id))
        assertEquals(calls + 1, scheduler.scheduleCalls)
    }

    @Test
    fun `failed next alarm or database update does not consume occurrence and can recover`() {
        val timer = timers.add(5000, "", "sound", repeating = true)
        time = timer.triggerAt
        scheduler.fail = true
        assertThrows(IllegalStateException::class.java) { timers.takeDue(timer.id, timer.triggerAt) }
        assertEquals(timer, store.find(timer.id))
        assertEquals(1, timers.list().size)
        scheduler.fail = false
        store.failAdvance = true
        assertThrows(IllegalStateException::class.java) { timers.takeDue(timer.id, timer.triggerAt) }
        assertFalse(scheduler.scheduled.containsKey(timer.id))
        assertEquals(timer, store.find(timer.id))
        store.failAdvance = false
        timers.restore(force = true)
        assertEquals(timer.triggerAt + 5000, scheduler.scheduled[timer.id]?.triggerAt)
        assertNull(store.find(timer.id)?.lastTriggerAt)
    }

    @Test
    fun `periodic deletion removes next occurrence and history and cancels future delivery`() {
        val timer = timers.add(5000, "", "sound", repeating = true)
        time = timer.triggerAt
        timers.takeDue(timer.id, timer.triggerAt)
        val next = store.find(timer.id)!!
        val historyRow = timers.list().last()
        timers.delete(historyRow.timer.id)
        assertEquals(emptyList<TimerOccurrence>(), timers.list())
        assertEquals(emptyMap<Long, TimerEntry>(), scheduler.scheduled)
        time = next.triggerAt
        assertNull(timers.takeDue(timer.id, next.triggerAt))
    }

    @Test
    fun `mixed list sorts periodic history and future with one shot rows and formats full period`() {
        val repeating = timers.add(10_000, "", "sound", repeating = true)
        time = repeating.triggerAt
        timers.takeDue(repeating.id, repeating.triggerAt)
        val future = timers.add(20_000, "", "sound")
        val tie = timers.add(10_000, "", "sound")
        assertEquals(listOf(future.id, tie.id, repeating.id, repeating.id), timers.list().map { it.timer.id })
        assertEquals(listOf(time + 20_000, time + 10_000, time + 10_000, time), timers.list().map { it.triggerAt })
        assertEquals("000:00:05", TimerDuration.format(5000))
        assertEquals("999:59:59", TimerDuration.format(TimerDuration.MAXIMUM_MILLIS))
    }

    private class FakeScheduler : TimerScheduler {
        val scheduled = mutableMapOf<Long, TimerEntry>()
        var allowed = true
        var fail = false
        var scheduleCalls = 0
        override fun canSchedule() = allowed
        override fun schedule(timer: TimerEntry) {
            if (fail) error("Simulated scheduling failure")
            scheduleCalls++
            scheduled[timer.id] = timer
        }
        override fun cancel(id: Long) { scheduled.remove(id) }
        override fun restore(timer: TimerEntry, force: Boolean) {
            if (force || !scheduled.containsKey(timer.id)) schedule(timer)
        }
    }

    private class MemoryStore : TimerStore {
        val rows = mutableMapOf<Long, TimerEntry>()
        var nextId = 0L
        var settings = TimerDefaults()
        var failRemember = false
        var failAdvance = false
        override fun defaults() = settings
        override fun rememberDefaults(defaults: TimerDefaults) {
            check(!failRemember) { "Simulated settings failure" }
            settings = defaults
        }
        override fun all() = rows.values.toList()
        override fun find(id: Long) = rows[id]
        override fun insert(triggerAt: Long, comment: String, soundUri: String, volumePercent: Int, vibrationEnabled: Boolean, periodMs: Long?): TimerEntry =
            TimerEntry(++nextId, triggerAt, comment, soundUri, volumePercent = volumePercent, vibrationEnabled = vibrationEnabled, periodMs = periodMs).also { rows[it.id] = it }

        override fun advance(timer: TimerEntry, nextTriggerAt: Long, firedAt: Long?): Boolean {
            check(!failAdvance) { "Simulated database failure" }
            val current = rows[timer.id] ?: return false
            if (current.status != TimerStatus.PENDING || current.triggerAt != timer.triggerAt || current.periodMs == null) return false
            rows[timer.id] = current.copy(
                triggerAt = nextTriggerAt,
                lastTriggerAt = if (firedAt != null) timer.triggerAt else current.lastTriggerAt,
                completedAt = firedAt ?: current.completedAt,
            )
            return true
        }

        override fun complete(id: Long, status: TimerStatus, completedAt: Long): Boolean {
            val timer = rows[id] ?: return false
            if (timer.status != TimerStatus.PENDING) return false
            rows[id] = timer.copy(status = status, completedAt = completedAt)
            return true
        }
        override fun delete(id: Long) { rows.remove(id) }
    }
}
