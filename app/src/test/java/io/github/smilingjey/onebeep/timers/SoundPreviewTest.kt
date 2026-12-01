package io.github.smilingjey.onebeep.timers

import java.util.concurrent.CountDownLatch
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SoundPreviewTest {
    @Test(timeout = 5000)
    fun `replacement and stop release old playback without overlap or error`() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val firstStarted = CountDownLatch(1)
        val lastStarted = CountDownLatch(1)
        val active = AtomicInteger()
        val maximum = AtomicInteger()
        val failures = AtomicInteger()
        val heard = CopyOnWriteArrayList<Pair<String, Int>>()
        val player = object : SignalPlayer {
            override fun play(soundUri: String, volumePercent: Int): Boolean {
                maximum.accumulateAndGet(active.incrementAndGet(), ::maxOf)
                try {
                    heard += soundUri to volumePercent
                    if (soundUri == "first") firstStarted.countDown()
                    if (soundUri == "last") lastStarted.countDown()
                    CountDownLatch(1).await()
                    return true
                } finally {
                    active.decrementAndGet()
                }
            }
        }
        val preview = SoundPreview(player)
        try {
            preview.play(scope, "first", 25) { failures.incrementAndGet() }
            assertTrue(firstStarted.await(2, TimeUnit.SECONDS))
            preview.play(scope, "middle", 50) { failures.incrementAndGet() }
            preview.play(scope, "last", 75) { failures.incrementAndGet() }
            assertTrue(lastStarted.await(2, TimeUnit.SECONDS))
            preview.stopAndAwait()
            assertEquals(1, maximum.get())
            assertEquals(0, active.get())
            assertEquals(0, failures.get())
            assertTrue(heard.contains("first" to 25))
            assertTrue(heard.contains("last" to 75))
        } finally {
            scope.cancel()
        }
    }

    @Test(timeout = 5000)
    fun `failure is reported and zero volume does not invoke player`() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val reported = CountDownLatch(1)
        val calls = AtomicInteger()
        val preview = SoundPreview(object : SignalPlayer {
            override fun play(soundUri: String, volumePercent: Int): Boolean {
                calls.incrementAndGet()
                return false
            }
        })
        try {
            preview.play(scope, "missing", 50) { reported.countDown() }
            assertTrue(reported.await(2, TimeUnit.SECONDS))
            preview.play(scope, "silent", 0) { error("Silence is not a failure") }
            scope.coroutineContext[Job]!!.children.toList().forEach { it.join() }
            assertEquals(1, calls.get())
        } finally {
            scope.cancel()
        }
    }
}
