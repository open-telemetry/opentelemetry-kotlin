package io.opentelemetry.kotlin.export

import io.opentelemetry.kotlin.AtomicBoolean
import io.opentelemetry.kotlin.AtomicLong
import io.opentelemetry.kotlin.error.SdkError
import io.opentelemetry.kotlin.error.SdkErrorHandler
import io.opentelemetry.kotlin.error.SdkErrorSeverity
import io.opentelemetry.kotlin.error.reportError
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

/**
 * Counts items dropped because the batch queue is full. The first drop is reported immediately, and
 * later drops at most once per [REPORT_INTERVAL], so a busy app doesn't flood [sdkErrorHandler].
 */
internal class DroppedTelemetryReporter(
    private val sdkErrorHandler: SdkErrorHandler,
    timeSource: TimeSource,
) {
    private val start = timeSource.markNow()
    private val unreported = AtomicLong()
    private val nextReportMs = AtomicLong()
    private val closed = AtomicBoolean(false)

    fun onDropped() {
        unreported.incrementAndGet()
        if (closed.get()) {
            // a producer that was still running during shutdown: nothing else will report this drop
            reportNow()
        } else {
            reportIfDue()
        }
    }

    /**
     * Reports the remaining drops. Any drop counted after this is reported immediately.
     */
    fun close() {
        closed.set(true)
        reportNow()
    }

    /**
     * Reports drops that haven't been reported yet, unless the last report was too recent.
     */
    fun reportIfDue() {
        if (unreported.get() == 0L) {
            return
        }
        val now = start.elapsedNow().inWholeMilliseconds
        val next = nextReportMs.get()
        if (now >= next && nextReportMs.compareAndSet(next, now + REPORT_INTERVAL.inWholeMilliseconds)) {
            reportNow()
        }
    }

    private fun reportNow() {
        val count = takeUnreported()
        if (count > 0) {
            sdkErrorHandler.reportError(
                SdkError.ApiMisuse(
                    api = "Batch processor",
                    message = "$count item(s) dropped because the queue was full",
                    severity = SdkErrorSeverity.WARNING,
                )
            )
        }
    }

    private fun takeUnreported(): Long {
        while (true) {
            val count = unreported.get()
            if (unreported.compareAndSet(count, 0)) {
                return count
            }
        }
    }

    internal companion object {
        val REPORT_INTERVAL: Duration = 30.seconds
    }
}
