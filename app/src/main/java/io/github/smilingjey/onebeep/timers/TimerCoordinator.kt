package io.github.smilingjey.onebeep.timers

class TimerCoordinator(
    private val store: TimerStore,
    private val scheduler: TimerScheduler,
    private val now: () -> Long = System::currentTimeMillis,
    private val changed: () -> Unit = {},
) {
    @Synchronized
    fun list(): List<TimerEntry> = store.all().sortedWith(
        compareByDescending<TimerEntry> { it.triggerAt }.thenByDescending { it.id },
    )

    @Synchronized
    fun defaults(): TimerDefaults = store.defaults()

    @Synchronized
    fun add(durationMs: Long, comment: String, soundUri: String, volumePercent: Int = SignalVolume.DEFAULT_PERCENT, vibrationEnabled: Boolean = false): TimerEntry {
        require(durationMs in TimerDuration.MINIMUM_MILLIS..TimerDuration.MAXIMUM_MILLIS) {
            "Укажите интервал от 000:00:05 до 999:59:59"
        }
        require(soundUri.isNotBlank()) { "Выберите звук" }
        SignalVolume.validate(volumePercent)
        if (!scheduler.canSchedule()) throw ExactAlarmAccessRequired()
        val timer = store.insert(now() + durationMs, comment.replace('\n', ' ').replace('\r', ' ').trim(), soundUri, volumePercent, vibrationEnabled)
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
    fun takeDue(id: Long): TimerEntry? {
        val timer = store.find(id) ?: return null
        if (timer.status != TimerStatus.PENDING) return null
        val timestamp = now()
        if (timer.triggerAt > timestamp) {
            scheduler.schedule(timer)
            return null
        }
        if (!store.complete(id, TimerStatus.FIRED, timestamp)) return null
        changed()
        return timer
    }

    @Synchronized
    fun restore(afterBoot: Boolean = false, force: Boolean = false) {
        val timestamp = now()
        var updated = false
        for (timer in store.all().filter { it.status == TimerStatus.PENDING }) {
            if (afterBoot && timer.triggerAt <= timestamp) {
                updated = store.complete(timer.id, TimerStatus.MISSED, timestamp) || updated
            } else if (scheduler.canSchedule()) {
                scheduler.restore(timer, force = afterBoot || force)
            }
        }
        if (updated) changed()
    }
}
