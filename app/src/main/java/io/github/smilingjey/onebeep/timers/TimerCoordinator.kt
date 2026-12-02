package io.github.smilingjey.onebeep.timers

class TimerCoordinator(
    private val store: TimerStore,
    private val scheduler: TimerScheduler,
    private val now: () -> Long = System::currentTimeMillis,
    private val changed: () -> Unit = {},
) {
    @Synchronized
    fun list(): List<TimerOccurrence> = store.all().flatMap { timer ->
        buildList {
            add(TimerOccurrence(timer))
            if (timer.periodMs != null) timer.lastTriggerAt?.let { add(TimerOccurrence(timer, it, TimerStatus.FIRED)) }
        }
    }.sortedWith(compareByDescending<TimerOccurrence> { it.triggerAt }.thenByDescending { it.timer.id })

    @Synchronized
    fun defaults(): TimerDefaults = store.defaults()

    @Synchronized
    fun add(durationMs: Long, comment: String, soundUri: String, volumePercent: Int = SignalVolume.DEFAULT_PERCENT, vibrationEnabled: Boolean = false, repeating: Boolean = false): TimerEntry {
        require(durationMs in TimerDuration.MINIMUM_MILLIS..TimerDuration.MAXIMUM_MILLIS) {
            "Укажите интервал от 000:00:05 до 999:59:59"
        }
        require(soundUri.isNotBlank()) { "Выберите звук" }
        SignalVolume.validate(volumePercent)
        if (!scheduler.canSchedule()) throw ExactAlarmAccessRequired()
        val timer = store.insert(now() + durationMs, comment.replace('\n', ' ').replace('\r', ' ').trim(), soundUri, volumePercent, vibrationEnabled, durationMs.takeIf { repeating })
        try {
            scheduler.schedule(timer)
            store.rememberDefaults(TimerDefaults(volumePercent, vibrationEnabled))
        } catch (error: Exception) {
            try {
                scheduler.cancel(timer.id)
            } catch (cleanupError: Exception) {
                error.addSuppressed(cleanupError)
            }
            store.delete(timer.id)
            throw error
        }
        changed()
        return timer
    }

    @Synchronized
    fun delete(id: Long) {
        val timer = store.find(id) ?: return
        scheduler.cancel(id)
        try {
            store.delete(id)
        } catch (error: Exception) {
            if (timer.status == TimerStatus.PENDING && scheduler.canSchedule()) scheduler.schedule(timer)
            throw error
        }
        changed()
    }

    @Synchronized
    fun takeDue(id: Long, expectedTriggerAt: Long? = null): TimerEntry? {
        val timer = store.find(id) ?: return null
        if (timer.status != TimerStatus.PENDING) return null
        if (expectedTriggerAt != null && expectedTriggerAt != timer.triggerAt) return null
        if (timer.periodMs != null && expectedTriggerAt == null) return null
        val timestamp = now()
        if (timer.triggerAt > timestamp) {
            scheduler.schedule(timer)
            return null
        }
        if (timer.periodMs != null) {
            advance(timer, timestamp, firedAt = timestamp)
        } else if (!store.complete(id, TimerStatus.FIRED, timestamp)) return null
        changed()
        return timer
    }

    @Synchronized
    fun restore(afterBoot: Boolean = false, force: Boolean = false) {
        val timestamp = now()
        var updated = false
        for (timer in store.all().filter { it.status == TimerStatus.PENDING }) {
            if ((afterBoot || force) && timer.periodMs != null && timer.triggerAt <= timestamp) {
                if (scheduler.canSchedule()) {
                    advance(timer, timestamp, firedAt = null)
                    updated = true
                }
            } else if (afterBoot && timer.triggerAt <= timestamp) {
                updated = store.complete(timer.id, TimerStatus.MISSED, timestamp) || updated
            } else if (scheduler.canSchedule()) {
                scheduler.restore(timer, force = afterBoot || force)
            }
        }
        if (updated) changed()
    }

    private fun advance(timer: TimerEntry, timestamp: Long, firedAt: Long?) {
        val period = checkNotNull(timer.periodMs)
        val next = Math.addExact(timer.triggerAt, Math.multiplyExact((timestamp - timer.triggerAt) / period + 1, period))
        try {
            scheduler.schedule(timer.copy(triggerAt = next))
            check(store.advance(timer, next, firedAt)) { "Periodic timer changed during delivery" }
        } catch (error: Exception) {
            try {
                scheduler.cancel(timer.id)
            } catch (cleanupError: Exception) {
                error.addSuppressed(cleanupError)
            }
            throw error
        }
    }
}
