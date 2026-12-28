package io.opentelemetry.kotlin.export

import io.opentelemetry.kotlin.ReentrantReadWriteLock

internal class OtlpFileExporter(
    private val sink: (String) -> Unit = { line -> print("$line\n") },
) {
    private val lock = ReentrantReadWriteLock()

    fun exportTelemetry(telemetry: List<String>): OtlpResponse {
        telemetry.forEach { line ->
            lock.write { sink(line) }
        }
        return OtlpResponse.Success
    }
}
