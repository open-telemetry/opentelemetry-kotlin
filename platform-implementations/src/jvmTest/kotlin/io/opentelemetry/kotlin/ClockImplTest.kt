package io.opentelemetry.kotlin

import java.time.Instant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

internal class ClockImplTest {

    @Test
    fun `epoch nanos combine epoch second and nano fields`() {
        // 2023-11-14T22:13:20Z plus 123456789 ns
        val instant = Instant.ofEpochSecond(1_700_000_000L, 123_456_789L)
        assertEquals(1_700_000_000L * 1_000_000_000L + 123_456_789L, instantToEpochNanos(instant))
    }

    @Test
    fun `epoch nanos handle zero and max nano components`() {
        assertEquals(0L, instantToEpochNanos(Instant.EPOCH))
        assertEquals(
            1_700_000_000L * 1_000_000_000L + 999_999_999L,
            instantToEpochNanos(Instant.ofEpochSecond(1_700_000_000L, 999_999_999L)),
        )
    }

    @Test
    fun `epoch nanos carry sub-second component correctly`() {
        // 500 ms into the second must land in the nanosecond digits, not the seconds.
        val instant = Instant.ofEpochSecond(1_700_000_001L, 500_000_000L)
        val nanos = instantToEpochNanos(instant)
        assertEquals(500_000_000L, nanos % 1_000_000_000L)
        assertEquals(1_700_000_001L, nanos / 1_000_000_000L)
    }

    @Test
    fun `getCurrentTimeNanos returns reasonable current UTC time`() {
        val timestamp = getCurrentTimeNanos()
        val timestampInSeconds = timestamp / 1_000_000_000L

        // Should be sometime after 2020 (timestamp > Jan 1, 2020)
        val jan2020 = 1577836800L // Jan 1, 2020 in seconds
        assertTrue(timestampInSeconds > jan2020)

        // Should be before year 2100 (timestamp < Jan 1, 2100)
        val jan2100 = 4102444800L // Jan 1, 2100 in seconds
        assertTrue(timestampInSeconds < jan2100)
    }

    @Test
    fun `getCurrentTimeNanos reflects wall clock without monotonic anchoring`() {
        // Two calls may return equal or even slightly earlier values if the system
        // clock is adjusted; only sanity-check magnitude, not monotonicity.
        val first = getCurrentTimeNanos()
        val second = getCurrentTimeNanos()
        assertTrue(first > 0L)
        assertTrue(second > 0L)
        assertTrue(kotlin.math.abs(second - first) < 60_000_000_000L) // within a minute
    }
}
