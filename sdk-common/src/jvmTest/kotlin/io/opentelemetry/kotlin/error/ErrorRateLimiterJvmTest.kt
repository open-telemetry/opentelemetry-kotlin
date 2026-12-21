package io.opentelemetry.kotlin.error

import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.minutes
import kotlin.time.TestTimeSource
import kotlin.time.TimeMark
import kotlin.time.TimeSource

internal class ErrorRateLimiterJvmTest {

    @Test
    fun testConcurrentAcquisitionAllowsOneWinnerInitiallyAndAfterInterval() {
        val timeSource = TestTimeSource()
        val interval = 1.minutes
        val limiter = ErrorRateLimiter(minInterval = interval, timeSource = timeSource)
        assertEquals(1, acquireConcurrently(limiter))
        timeSource += interval
        assertEquals(1, acquireConcurrently(limiter))
    }

    @Test
    fun testFailedCasRetriesAndObservesWinner() {
        val backing = TestTimeSource()
        val entered = CountDownLatch(1)
        val proceed = CountDownLatch(1)
        val pauseFirst = AtomicBoolean(true)
        val blockingSource = object : TimeSource {
            override fun markNow(): TimeMark = backing.markNow().also {
                if (pauseFirst.compareAndSet(true, false)) {
                    entered.countDown()
                    proceed.await(TIMEOUT_SECONDS, TimeUnit.SECONDS)
                }
            }
        }
        val limiter = ErrorRateLimiter(timeSource = blockingSource)
        val firstResult = AtomicBoolean(true)
        val firstThread = thread { firstResult.set(limiter.tryAcquire()) }
        try {
            assertTrue(entered.await(TIMEOUT_SECONDS, TimeUnit.SECONDS))
            assertTrue(limiter.tryAcquire())
        } finally {
            proceed.countDown()
        }
        firstThread.join(TimeUnit.SECONDS.toMillis(TIMEOUT_SECONDS))
        assertFalse(firstThread.isAlive)
        assertFalse(firstResult.get())
    }

    private fun acquireConcurrently(limiter: ErrorRateLimiter): Int {
        val ready = CountDownLatch(CALLERS)
        val start = CountDownLatch(1)
        val winners = AtomicInteger(0)
        val threads = List(CALLERS) {
            thread {
                ready.countDown()
                if (start.await(TIMEOUT_SECONDS, TimeUnit.SECONDS) && limiter.tryAcquire()) {
                    winners.incrementAndGet()
                }
            }
        }
        assertTrue(ready.await(TIMEOUT_SECONDS, TimeUnit.SECONDS))
        start.countDown()
        val joinMs = TimeUnit.SECONDS.toMillis(TIMEOUT_SECONDS)
        threads.forEach {
            it.join(joinMs)
            assertFalse(it.isAlive)
        }
        return winners.get()
    }

    private companion object {
        const val CALLERS = 8
        const val TIMEOUT_SECONDS = 5L
    }
}
