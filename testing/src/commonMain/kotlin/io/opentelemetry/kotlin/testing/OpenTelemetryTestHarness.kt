package io.opentelemetry.kotlin.testing

import io.opentelemetry.kotlin.ExperimentalApi
import io.opentelemetry.kotlin.OpenTelemetrySdk
import io.opentelemetry.kotlin.logging.data.LogRecordData
import io.opentelemetry.kotlin.tracing.data.SpanData
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/**
 * Sets up an opentelemetry-kotlin SDK that stores exported spans and log records in memory, so
 * that tests can assert on them.
 *
 * Telemetry is exported asynchronously, so use [awaitSpans] and [awaitLogs] to wait for it.
 */
@ExperimentalApi
public interface OpenTelemetryTestHarness {

    /**
     * The SDK instance under test. Call [OpenTelemetrySdk.shutdown] when the test is finished.
     */
    public val openTelemetry: OpenTelemetrySdk

    /**
     * A snapshot of spans that have been exported since the last [reset].
     */
    public val spans: List<SpanData>

    /**
     * A snapshot of log records that have been exported since the last [reset].
     */
    public val logs: List<LogRecordData>

    /**
     * Clears exported spans and log records. This does not wait for exports that are in flight.
     */
    public fun reset()

    /**
     * Waits until at least [count] spans have been exported or [timeout] passes, then returns a
     * snapshot of the exported spans. If [timeout] passes first, the snapshot may hold fewer than
     * [count] spans.
     */
    public suspend fun awaitSpans(count: Int, timeout: Duration = 5.seconds): List<SpanData>

    /**
     * Waits until at least [count] log records have been exported or [timeout] passes, then
     * returns a snapshot of the exported log records. If [timeout] passes first, the snapshot may
     * hold fewer than [count] log records.
     */
    public suspend fun awaitLogs(count: Int, timeout: Duration = 5.seconds): List<LogRecordData>
}
