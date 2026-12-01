package io.github.smilingjey.onebeep.platform

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.net.Uri
import android.util.Log
import androidx.core.net.toUri
import io.github.smilingjey.onebeep.timers.SignalPlayer
import io.github.smilingjey.onebeep.timers.SignalVolume
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

class TimerSoundPlayer(private val context: Context) : SignalPlayer {
    override fun play(soundUri: String, volumePercent: Int): Boolean {
        val gain = SignalVolume.gain(volumePercent)
        if (gain == 0f) {
            Log.d("OneBeep", "Signal muted at 0%")
            return true
        }
        val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(2)
        val candidates = listOf(
            soundUri.toUri(),
            RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION),
            RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM),
        ).distinct()
        for (uri in candidates) {
            if (System.nanoTime() >= deadline) break
            if (Thread.currentThread().isInterrupted) throw InterruptedException()
            if (playOnce(uri, deadline, gain, volumePercent)) return true
        }
        Log.e("OneBeep", "No accessible system sound could be played")
        return false
    }

    private fun playOnce(uri: Uri, deadline: Long, gain: Float, volumePercent: Int): Boolean {
        val player = MediaPlayer()
        val prepared = CountDownLatch(1)
        val finished = CountDownLatch(1)
        val failed = AtomicBoolean(false)
        var started = false
        return try {
            player.setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ALARM)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build(),
            )
            player.setOnCompletionListener { finished.countDown() }
            player.setOnPreparedListener { prepared.countDown() }
            player.setOnErrorListener { _, _, _ ->
                failed.set(true)
                prepared.countDown()
                finished.countDown()
                true
            }
            player.setDataSource(context, uri)
            player.isLooping = false
            player.prepareAsync()
            if (!prepared.await((deadline - System.nanoTime()).coerceAtLeast(0), TimeUnit.NANOSECONDS) || failed.get()) return false
            player.setVolume(gain, gain)
            player.start()
            started = true
            Log.d("OneBeep", "Signal playback started at $volumePercent% (gain $gain)")
            finished.await((deadline - System.nanoTime()).coerceAtLeast(0), TimeUnit.NANOSECONDS)
            !failed.get()
        } catch (error: InterruptedException) {
            throw error
        } catch (error: Exception) {
            Log.w("OneBeep", "Unable to play selected system sound; trying fallback", error)
            false
        } finally {
            try {
                if (started) {
                    try {
                        player.stop()
                        Log.d("OneBeep", "Signal playback stopped")
                    } catch (error: IllegalStateException) {
                        Log.w("OneBeep", "Sound player already stopped after an error", error)
                    }
                }
            } finally {
                player.release()
                Log.d("OneBeep", "Signal playback released")
            }
        }
    }
}
