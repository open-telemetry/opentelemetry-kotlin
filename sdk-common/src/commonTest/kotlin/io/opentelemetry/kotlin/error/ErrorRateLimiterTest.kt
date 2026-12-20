package io.opentelemetry.kotlin.error

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TestTimeSource

internal class ErrorRateLimiterTest {

    @Test
    fun `first call succeeds and repeated calls within interval are suppressed`() {
        val timeSource = TestTimeSource()
        val limiter = ErrorRateLimiter(minInterval = TEST_INTERVAL, timeSource = timeSource)

        assertTrue(limiter.tryAcquire())
        repeat(REPEAT_COUNT) {
            assertFalse(limiter.tryAcquire())
        }

        timeSource += TEST_INTERVAL - 1.seconds
        assertFalse(limiter.tryAcquire())

        timeSource += 1.seconds
        assertTrue(limiter.tryAcquire())
        assertFalse(limiter.tryAcquire())
    }

    @Test
    fun `zero interval allows every call`() {
        val limiter = ErrorRateLimiter(minInterval = Duration.ZERO, timeSource = TestTimeSource())

        repeat(3) {
            assertTrue(limiter.tryAcquire())
        }
    }

    @Test
    fun `negative interval is rejected`() {
        assertFailsWith<IllegalArgumentException> {
            ErrorRateLimiter(minInterval = (-1).seconds)
        }
    }

    @Test
    fun `rate limited reportUserCodeError suppresses floods and resumes after interval`() {
        val timeSource = TestTimeSource()
        val limiter = ErrorRateLimiter(minInterval = TEST_INTERVAL, timeSource = timeSource)
        val errors = mutableListOf<SdkError>()
        val handler = SdkErrorHandler { errors += it }
        val details = "op failed"

        repeat(REPEAT_COUNT) {
            handler.reportUserCodeError(IllegalStateException("boom-$it"), details, limiter)
        }
        assertEquals(1, errors.size)
        val first = errors.single() as SdkError.UserCodeError
        assertEquals(details, first.message)
        assertEquals("boom-0", first.cause.message)

        timeSource += TEST_INTERVAL
        handler.reportUserCodeError(IllegalStateException("boom-after"), details, limiter)
        assertEquals(2, errors.size)
        assertEquals("boom-after", (errors[1] as SdkError.UserCodeError).cause.message)
    }

    private companion object {
        const val REPEAT_COUNT = 5
        val TEST_INTERVAL: Duration = 1.minutes
    }
}
