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
        override fun all() = rows.values.toList()
        override fun find(id: Long) = rows[id]
        override fun insert(triggerAt: Long, comment: String, soundUri: String): TimerEntry =
            TimerEntry(++nextId, triggerAt, comment, soundUri).also { rows[it.id] = it }

        override fun complete(id: Long, status: TimerStatus, completedAt: Long): Boolean {
            val timer = rows[id] ?: return false
            if (timer.status != TimerStatus.PENDING) return false
            rows[id] = timer.copy(status = status, completedAt = completedAt)
            return true
        }
        override fun delete(id: Long) { rows.remove(id) }
    }
}
