package io.opentelemetry.kotlin

import java.time.Clock
import java.time.Instant

/**
 * Returns the current time in nanoseconds since the Unix epoch, matching
 * opentelemetry-java's `SystemClock`: epoch seconds and the nanosecond-of-second
 * component are read from the UTC system clock in a single instant, then combined.
 * Wall-clock adjustments (NTP, manual changes) are reflected immediately rather than
 * being masked by a monotonic anchor.
 */
public actual fun getCurrentTimeNanos(): Long =
    currentTimeNanos(Clock.systemUTC())

/** Reads the current instant from [clock] and converts it to epoch nanoseconds. */
internal fun currentTimeNanos(clock: Clock): Long =
    instantToEpochNanos(clock.instant())

/** Combines an [Instant]'s epoch second and nanosecond fields into epoch nanoseconds. */
internal fun instantToEpochNanos(instant: Instant): Long =
    instant.epochSecond * 1_000_000_000L + instant.nano
