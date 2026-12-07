package io.opentelemetry.kotlin

import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

internal class ClockImplTest {

    @Test
    fun `epoch nanos combine epoch second and nano fields`() {
        // 2023-11-14T22:13:20Z plus 123456789 ns
        val instant = Instant.ofEpochSecond(1_700_000_000L, 123_456_789L)
        assertEquals(1_700_000_000_123_456_789L, instantToEpochNanos(instant))
    }

    @Test
    fun `epoch nanos handle zero and boundary nano components`() {
        assertEquals(0L, instantToEpochNanos(Instant.EPOCH))
        assertEquals(
            1_700_000_000_999_999_999L,
            instantToEpochNanos(Instant.ofEpochSecond(1_700_000_000L, 999_999_999L)),
        )
    }

    @Test
    fun `production path preserves sub-millisecond precision`() {
        // A millisecond-resolution source would truncate 123456789 ns to 123000000 ns.
        val clock = Clock.fixed(Instant.ofEpochSecond(1_700_000_000L, 123_456_789L), ZoneOffset.UTC)
        assertEquals(1_700_000_000_123_456_789L, currentTimeNanos(clock))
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
}
