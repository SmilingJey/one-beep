package io.github.smilingjey.onebeep.timers

import java.util.concurrent.TimeUnit

interface SignalVibrator {
    /** False means unavailable or a failed platform request; audio must still be attempted. */
    fun vibrate(): Boolean
}

class TimerSignal(
    private val player: SignalPlayer,
    private val vibrator: SignalVibrator,
    private val elapsedMillis: () -> Long = { TimeUnit.NANOSECONDS.toMillis(System.nanoTime()) },
    private val waitMillis: (Long) -> Unit = Thread::sleep,
) {
    fun deliver(timer: TimerEntry) {
        val vibrating = timer.vibrationEnabled && vibrator.vibrate()
        val vibrationEnd = elapsedMillis() + VIBRATION_MILLIS
        try {
            player.play(timer.soundUri, timer.volumePercent)
        } finally {
            if (vibrating) {
                val remaining = vibrationEnd - elapsedMillis()
                if (remaining > 0) waitMillis(remaining)
            }
        }
    }

    companion object {
        const val VIBRATION_MILLIS = 500L
    }
}
