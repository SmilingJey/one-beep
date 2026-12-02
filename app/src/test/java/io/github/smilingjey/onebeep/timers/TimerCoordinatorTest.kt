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
        assertEquals(listOf(sameMoment.id, later.id, first.id), timers.list().map { it.id })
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
        assertEquals(listOf(existing), timers.list())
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
        assertEquals(listOf(existing), timers.list())
        assertEquals(setOf(existing.id), scheduler.scheduled.keys)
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
        override fun defaults() = settings
        override fun rememberDefaults(defaults: TimerDefaults) {
            check(!failRemember) { "Simulated settings failure" }
            settings = defaults
        }
        override fun all() = rows.values.toList()
        override fun find(id: Long) = rows[id]
        override fun insert(triggerAt: Long, comment: String, soundUri: String, volumePercent: Int, vibrationEnabled: Boolean): TimerEntry =
            TimerEntry(++nextId, triggerAt, comment, soundUri, volumePercent = volumePercent, vibrationEnabled = vibrationEnabled).also { rows[it.id] = it }

        override fun complete(id: Long, status: TimerStatus, completedAt: Long): Boolean {
            val timer = rows[id] ?: return false
            if (timer.status != TimerStatus.PENDING) return false
            rows[id] = timer.copy(status = status, completedAt = completedAt)
            return true
        }
        override fun delete(id: Long) { rows.remove(id) }
    }
}
