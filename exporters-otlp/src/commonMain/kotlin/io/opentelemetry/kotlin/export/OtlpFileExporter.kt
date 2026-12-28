package io.opentelemetry.kotlin.export

import io.opentelemetry.kotlin.ReentrantReadWriteLock

internal class OtlpFileExporter(
    private val sink: (String) -> Unit = { line -> print("$line\n") },
    private val flushSink: () -> Unit = {},
    private val closeSink: () -> Unit = {},
) {
    private val lock = ReentrantReadWriteLock()
    private var closed = false

    fun exportTelemetry(telemetry: List<String>): OtlpResponse {
        lock.write {
            if (!closed) {
                telemetry.forEach(sink)
                // Flush once per batch so buffered output is visible when the export finishes.
                flushSink()
            }
        }
        return OtlpResponse.Success
    }

    fun flush() {
        lock.write {
            if (!closed) {
                flushSink()
            }
        }
    }

    fun close() {
        lock.write {
            if (!closed) {
                closed = true
                flushSink()
                closeSink()
            }
        }
    }
}
