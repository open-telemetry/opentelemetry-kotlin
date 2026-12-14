package io.opentelemetry.kotlin.config.dsl.tracing

import io.opentelemetry.kotlin.behavior.ConsoleExporterBehavior
import io.opentelemetry.kotlin.behavior.tracing.BatchSpanProcessorBehavior
import io.opentelemetry.kotlin.behavior.tracing.SimpleSpanProcessorBehavior
import io.opentelemetry.kotlin.behavior.tracing.SpanExporterBehavior
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

internal class SpanProcessorConfigDslImplTest {

    @Test
    fun startsUnset() {
        assertNull(SpanProcessorConfigDslImpl().toBehavior())
    }

    @Test
    fun mapsSimple() {
        val dsl = SpanProcessorConfigDslImpl().apply {
            simple {
                exporter {
                    console()
                }
            }
        }
        assertEquals(
            SimpleSpanProcessorBehavior(
                exporter = SpanExporterBehavior(
                    console = ConsoleExporterBehavior()
                )
            ),
            dsl.toBehavior(),
        )
    }

    @Test
    fun mapsBatch() {
        val dsl = SpanProcessorConfigDslImpl().apply {
            batch {
                exporter {
                    console()
                }
                scheduleDelay = 1
                exporterTimeout = 2
                maxQueueSize = 3
                requestedQueueSize = 4
            }
        }
        assertEquals(
            BatchSpanProcessorBehavior(
                exporter = SpanExporterBehavior(
                    console = ConsoleExporterBehavior()
                ),
                scheduleDelay = 1,
                exportTimeout = 2,
                maxQueueSize = 3,
                requestedQueueSize = 4
            ),
            dsl.toBehavior(),
        )
    }

    @Test
    fun doesNotMapSimpleAndBatchTogether() {
        val dsl = SpanProcessorConfigDslImpl().apply {
            simple {
                exporter {
                    console()
                }
            }
            batch {
                exporter {
                    console()
                }
                scheduleDelay = 1
                exporterTimeout = 2
                maxQueueSize = 3
                requestedQueueSize = 4
            }
        }
        assertEquals(
            BatchSpanProcessorBehavior(
                exporter = SpanExporterBehavior(
                    console = ConsoleExporterBehavior()
                ),
                scheduleDelay = 1,
                exportTimeout = 2,
                maxQueueSize = 3,
                requestedQueueSize = 4
            ),
            dsl.toBehavior(),
        )
    }
}
