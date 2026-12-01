package io.github.smilingjey.onebeep.timers

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Serializes preview teardown and replacement, even when intermediate requests are cancelled. */
class SoundPreview(private val player: SignalPlayer) {
    private val playback = Mutex()
    private var job: Job? = null

    @Synchronized
    fun play(scope: CoroutineScope, soundUri: String, volumePercent: Int, onFailure: () -> Unit) {
        SignalVolume.validate(volumePercent)
        job?.cancel()
        job = scope.launch {
            try {
                playback.withLock {
                    if (volumePercent != 0 && !runInterruptible(Dispatchers.IO) { player.play(soundUri, volumePercent) }) {
                        onFailure()
                    }
                }
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                onFailure()
            }
        }
    }

    @Synchronized
    fun stop(): Job? = job?.also { it.cancel() }

    suspend fun stopAndAwait() {
        stop()
        playback.withLock { /* Wait for every cancelled preview to release its player. */ }
    }
}
