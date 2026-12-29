package io.opentelemetry.kotlin.testing

import io.opentelemetry.kotlin.OpenTelemetrySdk
import io.opentelemetry.kotlin.createOpenTelemetry
import io.opentelemetry.kotlin.logging.data.LogRecordData
import io.opentelemetry.kotlin.logging.export.InMemoryLogRecordExporter
import io.opentelemetry.kotlin.logging.export.inMemoryLogRecordExporter
import io.opentelemetry.kotlin.logging.export.simpleLogRecordProcessor
import io.opentelemetry.kotlin.tracing.data.SpanData
import io.opentelemetry.kotlin.tracing.export.InMemorySpanExporter
import io.opentelemetry.kotlin.tracing.export.inMemorySpanExporter
import io.opentelemetry.kotlin.tracing.export.simpleSpanProcessor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds

internal class OpenTelemetryTestHarnessImpl : OpenTelemetryTestHarness {

    private lateinit var spanExporter: InMemorySpanExporter
    private lateinit var logRecordExporter: InMemoryLogRecordExporter

    override val openTelemetry: OpenTelemetrySdk = createOpenTelemetry {
        // OTEL_SDK_DISABLED would otherwise turn the harness into a no-op that collects nothing.
        disabled(false)
        tracerProvider {
            // Use the SDK's default sampler, so that OTEL_TRACES_SAMPLER can't drop every span.
            sampler { parentBased(root = alwaysOn()) }
            export {
                spanExporter = inMemorySpanExporter()
                simpleSpanProcessor(spanExporter)
            }
        }
        loggerProvider {
            export {
                logRecordExporter = inMemoryLogRecordExporter()
                simpleLogRecordProcessor(logRecordExporter)
            }
        }
    }

    override val spans: List<SpanData>
        get() = spanExporter.exportedSpans

    override val logs: List<LogRecordData>
        get() = logRecordExporter.exportedLogRecords

    override fun reset() {
        spanExporter.reset()
        logRecordExporter.reset()
    }

    override suspend fun awaitSpans(count: Int, timeout: Duration): List<SpanData> =
        awaitCount(count, timeout) { spans }

    override suspend fun awaitLogs(count: Int, timeout: Duration): List<LogRecordData> =
        awaitCount(count, timeout) { logs }

    // Exports run on another dispatcher, so poll in real time even when called from runTest.
    private suspend fun <T> awaitCount(count: Int, timeout: Duration, snapshot: () -> List<T>): List<T> =
        withContext(Dispatchers.Default) {
            withTimeoutOrNull(timeout) {
                var current = snapshot()
                while (current.size < count) {
                    delay(POLL_INTERVAL)
                    current = snapshot()
                }
                current
            } ?: snapshot()
        }

    private companion object {
        val POLL_INTERVAL = 10.milliseconds
    }
}
