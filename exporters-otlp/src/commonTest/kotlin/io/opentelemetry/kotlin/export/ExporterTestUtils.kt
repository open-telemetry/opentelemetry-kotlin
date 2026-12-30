package io.opentelemetry.kotlin.export

import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlin.test.assertEquals

internal suspend fun <T : TelemetryCloseable, R> T.withShutdown(
    block: suspend (T) -> R,
): R = try {
    block(this)
} finally {
    withContext(NonCancellable) {
        shutdown()
    }
}

internal suspend fun <T : TelemetryCloseable> assertFactoryRetries(
    create: (OtlpHttpExporterConfigDsl.() -> Unit) -> T,
    export: suspend (T) -> OperationResultCode,
) {
    // Leave the interval cap at its default so it cannot mask a missing initial delay.
    assertRetryAttempts(create, export, expectedAttempts = 2) {
        initialRetryDelayMs = 1
        maxAttempts = 2
    }
    assertRetryAttempts(create, export, expectedAttempts = 3, retryAfterSeconds = "60") {
        maxRetryIntervalMs = 2
        maxAttempts = 3
    }
}

private suspend fun <T : TelemetryCloseable> assertRetryAttempts(
    create: (OtlpHttpExporterConfigDsl.() -> Unit) -> T,
    export: suspend (T) -> OperationResultCode,
    expectedAttempts: Int,
    retryAfterSeconds: String? = null,
    configure: OtlpHttpExporterConfigDsl.() -> Unit,
) = withContext(Dispatchers.Default) {
    val started = CompletableDeferred<Unit>()
    val release = CompletableDeferred<Unit>()
    val engine = MockEngine {
        started.complete(Unit)
        release.await()
        if (retryAfterSeconds == null) {
            respond("", HttpStatusCode.ServiceUnavailable)
        } else {
            respond("", HttpStatusCode.ServiceUnavailable, headersOf(HttpHeaders.RetryAfter, retryAfterSeconds))
        }
    }
    try {
        val exporter = create {
            endpoint = DEFAULT_OTLP_HTTP_ENDPOINT
            httpClientEngine = engine
            configure()
        }
        exporter.withShutdown {
            try {
                assertEquals(OperationResultCode.Success, export(it))
                withTimeout(5_000) { started.await() }
                // Start flushing while the first request is still in flight.
                val flush = async(start = CoroutineStart.UNDISPATCHED) { it.forceFlush() }
                release.complete(Unit)
                assertEquals(OperationResultCode.Failure, flush.await())
                assertEquals(expectedAttempts, engine.requestHistory.size)
            } finally {
                release.complete(Unit)
            }
        }
    } finally {
        engine.close()
    }
}
