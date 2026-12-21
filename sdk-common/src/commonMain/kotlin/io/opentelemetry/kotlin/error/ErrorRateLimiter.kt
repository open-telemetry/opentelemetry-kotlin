package io.opentelemetry.kotlin.error

import io.opentelemetry.kotlin.AtomicReference
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.TimeMark
import kotlin.time.TimeSource

/**
 * Limits how often a repeating error on a hot path is reported, allowing at most one report per
 * [minInterval]. Thread-safe; [timeSource] is for test clocks ([TimeSource.Monotonic] in prod).
 */
public class ErrorRateLimiter(
    private val minInterval: Duration = DEFAULT_INTERVAL,
    private val timeSource: TimeSource = TimeSource.Monotonic,
) {
    init {
        require(!minInterval.isNegative()) { "minInterval must be non-negative" }
    }

    private val lastReported = AtomicReference<TimeMark?>(null)

    /**
     * Returns true if enough time has elapsed since the previous accepted report (or if this is
     * the first call) and claims the current window; returns false otherwise.
     */
    public fun tryAcquire(): Boolean {
        if (minInterval == Duration.ZERO) {
            return true
        }
        while (true) {
            val previous = lastReported.get()
            if (previous != null && previous.elapsedNow() < minInterval) {
                return false
            }
            val now = timeSource.markNow()
            if (lastReported.compareAndSet(previous, now)) {
                return true
            }
        }
    }

    private companion object {
        val DEFAULT_INTERVAL: Duration = 1.minutes
    }
}
