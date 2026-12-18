package io.opentelemetry.kotlin.export

import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.withContext

internal suspend fun <T : TelemetryCloseable, R> T.withShutdown(
    block: suspend (T) -> R,
): R = try {
    block(this)
} finally {
    withContext(NonCancellable) {
        shutdown()
    }
}

/** Starts an export without waiting for its result. The telemetry is queued before this returns. */
internal fun <T> TestScope.exportInBackground(
    exporter: TelemetryExporter<T>,
    telemetry: List<T>,
): Deferred<OperationResultCode> = backgroundScope.async(start = CoroutineStart.UNDISPATCHED) {
    exporter.export(telemetry)
}
