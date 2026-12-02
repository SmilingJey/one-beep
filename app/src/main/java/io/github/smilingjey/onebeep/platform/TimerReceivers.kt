package io.github.smilingjey.onebeep.platform

import android.app.AlarmManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.PowerManager
import android.util.Log
import io.github.smilingjey.onebeep.OneBeepApplication
import kotlin.concurrent.thread
import kotlinx.coroutines.runBlocking

class TimerAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != AndroidTimerScheduler.ACTION_FIRE) return
        val id = intent.getLongExtra(AndroidTimerScheduler.EXTRA_TIMER_ID, -1)
        if (id <= 0) return
        val expectedTriggerAt = if (intent.hasExtra(AndroidTimerScheduler.EXTRA_TRIGGER_AT)) {
            intent.getLongExtra(AndroidTimerScheduler.EXTRA_TRIGGER_AT, -1)
        } else null
        runAsync(context) {
            val container = (context.applicationContext as OneBeepApplication).container
            val timer = container.coordinator.takeDue(id, expectedTriggerAt) ?: return@runAsync
            runBlocking { container.soundPreview.stopAndAwait() }
            container.signal.deliver(timer)
        }
    }
}

class TimerRestoreReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action !in setOf(
                Intent.ACTION_BOOT_COMPLETED,
                Intent.ACTION_MY_PACKAGE_REPLACED,
                AlarmManager.ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED,
            )
        ) return
        runAsync(context) {
            val container = (context.applicationContext as OneBeepApplication).container
            container.coordinator.restore(afterBoot = intent.action == Intent.ACTION_BOOT_COMPLETED, force = true)
        }
    }
}

private fun BroadcastReceiver.runAsync(context: Context, work: () -> Unit) {
    val pending = goAsync()
    thread(name = "OneBeep-alarm") {
        val power = context.getSystemService(PowerManager::class.java)
        val wakeLock = power.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "OneBeep:AlarmDelivery")
        try {
            wakeLock.acquire(8_000)
            work()
        } catch (error: Exception) {
            Log.e("OneBeep", "Timer delivery or restore failed", error)
        } finally {
            try {
                if (wakeLock.isHeld) wakeLock.release()
            } finally {
                pending.finish()
            }
        }
    }
}
