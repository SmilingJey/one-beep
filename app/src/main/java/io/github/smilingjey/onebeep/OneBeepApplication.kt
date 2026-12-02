package io.github.smilingjey.onebeep

import android.app.Application
import io.github.smilingjey.onebeep.data.SoundPreferences
import io.github.smilingjey.onebeep.data.SqliteTimerStore
import io.github.smilingjey.onebeep.platform.AndroidTimerScheduler
import io.github.smilingjey.onebeep.platform.TimerSoundPlayer
import io.github.smilingjey.onebeep.platform.AndroidTimerVibrator
import io.github.smilingjey.onebeep.timers.TimerCoordinator
import io.github.smilingjey.onebeep.timers.SoundPreview
import io.github.smilingjey.onebeep.timers.TimerSignal
import kotlinx.coroutines.flow.MutableStateFlow

class OneBeepApplication : Application() {
    val container: AppContainer by lazy { AppContainer(this) }
}

class AppContainer(application: Application) {
    val changes = MutableStateFlow(0L)
    val scheduler = AndroidTimerScheduler(application)
    val soundPreferences = SoundPreferences(application)
    val soundPlayer = TimerSoundPlayer(application)
    val soundPreview = SoundPreview(soundPlayer)
    val vibrator = AndroidTimerVibrator(application)
    val signal = TimerSignal(soundPlayer, vibrator)
    val coordinator = TimerCoordinator(SqliteTimerStore(application), scheduler) {
        changes.value += 1
    }
}
