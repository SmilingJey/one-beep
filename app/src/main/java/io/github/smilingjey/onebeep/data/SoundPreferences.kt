package io.github.smilingjey.onebeep.data

import android.content.Context
import android.annotation.SuppressLint
import android.media.RingtoneManager
import io.github.smilingjey.onebeep.timers.SoundChoice

class SoundPreferences(context: Context) {
    private val preferences = context.getSharedPreferences("settings", Context.MODE_PRIVATE)

    fun get(): SoundChoice = SoundChoice(
        uri = preferences.getString("sound_uri", null)
            ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION).toString(),
        title = preferences.getString("sound_title", null) ?: "По умолчанию",
    )

    @SuppressLint("UseKtx") // KTX edit discards the commit result needed to report disk failures.
    fun set(choice: SoundChoice) {
        check(preferences.edit().putString("sound_uri", choice.uri).putString("sound_title", choice.title).commit()) {
            "Не удалось сохранить выбранный звук"
        }
    }
}
