package io.github.smilingjey.onebeep.platform

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.net.toUri
import io.github.smilingjey.onebeep.MainActivity
import io.github.smilingjey.onebeep.timers.TimerEntry
import io.github.smilingjey.onebeep.timers.TimerScheduler

class AndroidTimerScheduler(private val context: Context) : TimerScheduler {
    private val alarms = context.getSystemService(AlarmManager::class.java)

    override fun canSchedule(): Boolean = Build.VERSION.SDK_INT < 31 || alarms.canScheduleExactAlarms()

    override fun schedule(timer: TimerEntry) {
        val show = PendingIntent.getActivity(
            context, 0,
            Intent(context, MainActivity::class.java).putExtra(MainActivity.OPEN_LIST, true),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val operation = PendingIntent.getBroadcast(
            context, 0, alarmIntent(timer.id).putExtra(EXTRA_TRIGGER_AT, timer.triggerAt),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        alarms.setAlarmClock(AlarmManager.AlarmClockInfo(timer.triggerAt, show), operation)
    }

    override fun cancel(id: Long) {
        val pending = PendingIntent.getBroadcast(
            context, 0, alarmIntent(id), PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE,
        ) ?: return
        alarms.cancel(pending)
        pending.cancel()
    }

    override fun restore(timer: TimerEntry, force: Boolean) {
        val existing = PendingIntent.getBroadcast(
            context, 0, alarmIntent(timer.id),
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE,
        )
        if (force || existing == null) schedule(timer)
    }

    private fun alarmIntent(id: Long): Intent = Intent(context, TimerAlarmReceiver::class.java)
            .setAction(ACTION_FIRE)
            .setData("onebeep://timer/$id".toUri())
            .putExtra(EXTRA_TIMER_ID, id)

    companion object {
        const val ACTION_FIRE = "io.github.smilingjey.onebeep.FIRE_TIMER"
        const val EXTRA_TIMER_ID = "timer_id"
        const val EXTRA_TRIGGER_AT = "trigger_at"
    }
}
