package io.github.smilingjey.onebeep.ui

import android.content.Context
import android.media.RingtoneManager
import android.net.Uri
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import io.github.smilingjey.onebeep.AppContainer
import io.github.smilingjey.onebeep.timers.SoundChoice
import io.github.smilingjey.onebeep.timers.TimerDuration
import io.github.smilingjey.onebeep.timers.TimerOccurrence
import io.github.smilingjey.onebeep.timers.TimerDefaults
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class TimerUiState(
    val showForm: Boolean = true,
    val formVersion: Int = 0,
    val timers: List<TimerOccurrence> = emptyList(),
    val sound: SoundChoice = SoundChoice(
        RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION).toString(), "По умолчанию",
    ),
    val canSchedule: Boolean = true,
    val volumePercent: Int? = null,
    val vibrationEnabled: Boolean? = null,
    val canVibrate: Boolean = true,
    val busy: Boolean = false,
    val error: String? = null,
)

class TimerViewModel(private val container: AppContainer) : ViewModel() {
    private val mutableState = MutableStateFlow(TimerUiState())
    val state = mutableState.asStateFlow()

    init {
        viewModelScope.launch {
            container.changes.drop(1).collect { reload() }
        }
    }

    fun resume() {
        viewModelScope.launch { reload(restore = true) }
    }

    fun showForm() {
        stopPreview()
        mutableState.update { it.copy(showForm = true, formVersion = it.formVersion + 1, volumePercent = null, vibrationEnabled = null, error = null) }
        viewModelScope.launch { reload() }
    }

    fun showList() {
        stopPreview()
        mutableState.update { it.copy(showForm = false, error = null) }
    }

    fun clearError() {
        mutableState.update { it.copy(error = null) }
    }

    fun reportError(message: String) {
        mutableState.update { it.copy(error = message) }
    }

    fun changeVolume(percent: Int) {
        if (mutableState.value.busy || !mutableState.value.showForm || mutableState.value.volumePercent == percent) return
        io.github.smilingjey.onebeep.timers.SignalVolume.validate(percent)
        stopPreview()
        mutableState.update { it.copy(volumePercent = percent, error = null) }
    }

    fun previewVolume() {
        val snapshot = mutableState.value
        if (snapshot.busy || !snapshot.showForm) return
        val volume = snapshot.volumePercent ?: return
        container.soundPreview.play(viewModelScope, snapshot.sound.uri, volume) {
            reportError("Не удалось воспроизвести звук. Проверьте выбранный звук")
        }
    }

    fun changeVibration(enabled: Boolean) {
        if (mutableState.value.busy || !mutableState.value.showForm || !mutableState.value.canVibrate) return
        mutableState.update { it.copy(vibrationEnabled = enabled, error = null) }
    }

    fun stopPreview() {
        container.soundPreview.stop()
    }

    override fun onCleared() {
        stopPreview()
        super.onCleared()
    }

    fun add(hours: String, minutes: String, seconds: String, comment: String, repeating: Boolean) = perform {
        stopPreview()
        val duration = TimerDuration.milliseconds(hours, minutes, seconds)
        val snapshot = mutableState.value
        val volume = checkNotNull(snapshot.volumePercent) { "Volume not loaded" }
        val vibration = checkNotNull(snapshot.vibrationEnabled) { "Vibration setting not loaded" }
        withContext(Dispatchers.IO) { container.coordinator.add(duration, comment, snapshot.sound.uri, volume, vibration, repeating) }
        mutableState.update { it.copy(showForm = false) }
    }

    fun delete(id: Long) = perform {
        withContext(Dispatchers.IO) { container.coordinator.delete(id) }
    }

    fun chooseSound(context: Context, uri: Uri) = perform {
        val choice = withContext(Dispatchers.IO) {
            val ringtone = RingtoneManager.getRingtone(context, uri)
            val title = try { ringtone?.getTitle(context) ?: "Выбранный звук" } finally { ringtone?.stop() }
            SoundChoice(uri.toString(), title).also(container.soundPreferences::set)
        }
        mutableState.update { it.copy(sound = choice) }
    }

    private fun perform(action: suspend () -> Unit) {
        if (mutableState.value.busy) return
        mutableState.update { it.copy(busy = true, error = null) }
        viewModelScope.launch {
            try {
                action()
                reload()
            } catch (error: Exception) {
                handleError(error)
            } finally {
                mutableState.update { it.copy(busy = false) }
            }
        }
    }

    private suspend fun reload(restore: Boolean = false) {
        try {
            val formVersion = mutableState.value.formVersion
            val snapshot = withContext(Dispatchers.IO) {
                if (restore) container.coordinator.restore()
                Snapshot(container.coordinator.list(), container.soundPreferences.get(), container.scheduler.canSchedule(), container.coordinator.defaults(), container.vibrator.isAvailable())
            }
            mutableState.update {
                it.copy(
                    timers = snapshot.timers, sound = snapshot.sound, canSchedule = snapshot.canSchedule,
                    volumePercent = it.volumePercent ?: snapshot.defaults.volumePercent.takeIf { _ -> it.formVersion == formVersion },
                    vibrationEnabled = it.vibrationEnabled ?: snapshot.defaults.vibrationEnabled.takeIf { _ -> it.formVersion == formVersion },
                    canVibrate = snapshot.canVibrate,
                )
            }
        } catch (error: Exception) {
            handleError(error)
        }
    }

    private data class Snapshot(val timers: List<TimerOccurrence>, val sound: SoundChoice, val canSchedule: Boolean, val defaults: TimerDefaults, val canVibrate: Boolean)

    private fun handleError(error: Exception) {
        if (error is CancellationException) throw error
        if (error !is IllegalArgumentException && error !is io.github.smilingjey.onebeep.timers.ExactAlarmAccessRequired) {
            Log.e("OneBeep", "Timer operation failed", error)
        }
        val message = when (error) {
            is IllegalArgumentException -> error.message ?: "Проверьте введённые значения"
            is io.github.smilingjey.onebeep.timers.ExactAlarmAccessRequired,
            is SecurityException,
            -> "Разрешите точные сигналы в настройках Android"
            else -> "Не удалось выполнить действие. Попробуйте ещё раз"
        }
        mutableState.update { it.copy(error = message) }
    }

    class Factory(private val container: AppContainer) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T = TimerViewModel(container) as T
    }
}
