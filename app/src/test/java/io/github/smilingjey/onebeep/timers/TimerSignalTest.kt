package io.github.smilingjey.onebeep.timers

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class TimerSignalTest {
    private var elapsed = 0L
    private val events = mutableListOf<String>()
    private var soundMillis = 0L
    private var soundFailure = false
    private var vibratorAvailable = true
    private val signal = TimerSignal(
        player = object : SignalPlayer {
            override fun play(soundUri: String, volumePercent: Int): Boolean {
                events += "sound:$soundUri:$volumePercent"
                elapsed += soundMillis
                if (soundFailure) error("Failed sound")
                return true
            }
        },
        vibrator = object : SignalVibrator {
            override fun vibrate(): Boolean {
                events += "vibrate"
                return vibratorAvailable
            }
        },
        elapsedMillis = { elapsed },
        waitMillis = { events += "wait:$it"; elapsed += it },
    )

    @Test
    fun `disabled vibration leaves sound alone without delay`() {
        signal.deliver(timer(vibration = false, volume = 25))
        assertEquals(listOf("sound:chosen:25"), events)
        assertEquals(0, elapsed)
    }

    @Test
    fun `muted timer starts one pulse and retains delivery until pulse ends`() {
        signal.deliver(timer(vibration = true, volume = 0))
        assertEquals(listOf("vibrate", "sound:chosen:0", "wait:500"), events)
        assertEquals(500, elapsed)
    }

    @Test
    fun `short sound waits only remaining pulse time while long sound needs no delay`() {
        soundMillis = 120
        signal.deliver(timer(vibration = true, volume = 50))
        assertEquals(listOf("vibrate", "sound:chosen:50", "wait:380"), events)
        events.clear()
        soundMillis = 1000
        signal.deliver(timer(vibration = true, volume = 75))
        assertEquals(listOf("vibrate", "sound:chosen:75"), events)
    }

    @Test
    fun `audio failure cannot cut pulse short`() {
        soundFailure = true
        assertThrows(IllegalStateException::class.java) { signal.deliver(timer(vibration = true, volume = 100)) }
        assertEquals(listOf("vibrate", "sound:chosen:100", "wait:500"), events)
    }

    @Test
    fun `unavailable vibration still attempts sound without extra delay`() {
        vibratorAvailable = false
        signal.deliver(timer(vibration = true, volume = 75))
        assertEquals(listOf("vibrate", "sound:chosen:75"), events)
    }

    private fun timer(vibration: Boolean, volume: Int) = TimerEntry(1, 0, "", "chosen", volumePercent = volume, vibrationEnabled = vibration)
}
