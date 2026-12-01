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
import io.github.smilingjey.onebeep.timers.TimerEntry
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
    val timers: List<TimerEntry> = emptyList(),
    val sound: SoundChoice = SoundChoice(
        RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION).toString(), "По умолчанию",
    ),
    val canSchedule: Boolean = true,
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
        mutableState.update { it.copy(showForm = true, formVersion = it.formVersion + 1, error = null) }
    }

    fun showList() {
        mutableState.update { it.copy(showForm = false, error = null) }
    }

    fun clearError() {
        mutableState.update { it.copy(error = null) }
    }

    fun reportError(message: String) {
        mutableState.update { it.copy(error = message) }
    }

    fun add(hours: String, minutes: String, seconds: String, comment: String) = perform {
        val duration = TimerDuration.milliseconds(hours, minutes, seconds)
        val soundUri = mutableState.value.sound.uri
        withContext(Dispatchers.IO) { container.coordinator.add(duration, comment, soundUri) }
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
            val snapshot = withContext(Dispatchers.IO) {
                if (restore) container.coordinator.restore()
                Triple(container.coordinator.list(), container.soundPreferences.get(), container.scheduler.canSchedule())
            }
            mutableState.update { it.copy(timers = snapshot.first, sound = snapshot.second, canSchedule = snapshot.third) }
        } catch (error: Exception) {
            handleError(error)
        }
    }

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
