package io.opentelemetry.kotlin.metrics.export

import io.opentelemetry.kotlin.error.NoopSdkErrorHandler
import io.opentelemetry.kotlin.export.OperationResultCode
import io.opentelemetry.kotlin.metrics.data.FakeMetricData
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Duration.Companion.seconds

/**
 * The specification requires `forceFlush` and `shutdown` to be safe to call concurrently. Several
 * threads call them at once on one guard: the exporter must be shut down exactly once, and an
 * export that starts after shutdown has returned must fail.
 */
@Suppress("InjectDispatcher")
internal class GuardedMetricExporterConcurrencyTest {

    private val batch = listOf(FakeMetricData())

    @Test
    fun racingShutdownsAndFlushesShutTheExporterDownOnce() = runBlocking {
        withTimeout(60.seconds) {
            repeat(ITERATIONS) {
                val delegate = FakeMetricExporter()
                val guarded = GuardedMetricExporter(delegate, NoopSdkErrorHandler)
                coroutineScope {
                    repeat(4) {
                        launch(Dispatchers.Default) { guarded.shutdown() }
                        launch(Dispatchers.Default) { guarded.forceFlush() }
                    }
                }
                assertEquals(1, delegate.shutdownCalls)
                assertEquals(OperationResultCode.Failure, guarded.export(batch))
            }
        }
    }

    private companion object {
        const val ITERATIONS = 500
    }
}
