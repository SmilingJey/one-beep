package io.github.smilingjey.onebeep.platform

import android.content.Context
import android.media.AudioAttributes
import android.os.Build
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.util.Log
import io.github.smilingjey.onebeep.timers.SignalVibrator
import io.github.smilingjey.onebeep.timers.TimerSignal

class AndroidTimerVibrator(context: Context) : SignalVibrator {
    private val vibrator = if (Build.VERSION.SDK_INT >= 31) {
        context.getSystemService(VibratorManager::class.java)?.defaultVibrator
    } else {
        context.getSystemService(Vibrator::class.java)
    }

    fun isAvailable(): Boolean = vibrator?.hasVibrator() == true

    override fun vibrate(): Boolean = try {
        val motor = vibrator
        if (motor == null || !motor.hasVibrator()) {
            Log.w("OneBeep", "Vibration unavailable on this device")
            false
        } else {
            val effect = VibrationEffect.createOneShot(TimerSignal.VIBRATION_MILLIS, VibrationEffect.DEFAULT_AMPLITUDE)
            if (Build.VERSION.SDK_INT >= 33) {
                motor.vibrate(effect, VibrationAttributes.Builder().setUsage(VibrationAttributes.USAGE_ALARM).build())
            } else {
                @Suppress("DEPRECATION") // API26–32 use alarm AudioAttributes for background delivery.
                motor.vibrate(effect, AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).build())
            }
            Log.d("OneBeep", "Alarm vibration requested for ${TimerSignal.VIBRATION_MILLIS} ms")
            true
        }
    } catch (error: Exception) {
        Log.e("OneBeep", "Unable to request alarm vibration; audio will continue", error)
        false
    }
}
