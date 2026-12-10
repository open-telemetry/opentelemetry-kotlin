package io.opentelemetry.kotlin

import io.opentelemetry.kotlin.config.DeclarativeBehaviorReader
import io.opentelemetry.kotlin.tracing.export.FakeSpanExporter
import io.opentelemetry.kotlin.tracing.export.batchSpanProcessorWithDispatcher
import kotlinx.coroutines.CoroutineDispatcher
import kotlin.coroutines.CoroutineContext
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.time.Duration.Companion.milliseconds

@OptIn(ExperimentalApi::class, InternalApi::class)
internal class CreateCompatOpenTelemetryFailedConfigWorkerTest {

    @Test
    fun `failed config read does not start a DSL-created batch worker`() {
        val dispatcher = RecordingDispatcher()

        assertFailsWith<IllegalStateException> {
            createCompatOpenTelemetry {
                configFile(DeclarativeBehaviorReader { error("invalid config") }, "otel.yaml")
                tracerProvider {
                    export {
                        batchSpanProcessorWithDispatcher(
                            exporter = FakeSpanExporter(),
                            maxQueueSize = 10,
                            scheduleDelay = 1.milliseconds,
                            exportTimeout = 100.milliseconds,
                            maxExportBatchSize = 10,
                            dispatcher = dispatcher,
                        )
                    }
                }
            }
        }

        assertEquals(0, dispatcher.dispatchCount)
    }

    private class RecordingDispatcher : CoroutineDispatcher() {
        var dispatchCount = 0

        override fun dispatch(context: CoroutineContext, block: Runnable) {
            dispatchCount++
            block.run()
        }
    }
}
