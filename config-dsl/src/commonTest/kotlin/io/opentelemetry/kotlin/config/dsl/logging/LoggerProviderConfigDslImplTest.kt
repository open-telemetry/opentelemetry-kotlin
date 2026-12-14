package io.opentelemetry.kotlin.config.dsl.logging

import io.opentelemetry.kotlin.behavior.ConsoleExporterBehavior
import io.opentelemetry.kotlin.behavior.logging.BatchLogRecordProcessorBehavior
import io.opentelemetry.kotlin.behavior.logging.LogRecordExporterBehavior
import io.opentelemetry.kotlin.behavior.logging.LogRecordLimitsBehavior
import io.opentelemetry.kotlin.behavior.logging.LogRecordProcessorBehavior
import io.opentelemetry.kotlin.behavior.logging.LoggerProviderBehavior
import io.opentelemetry.kotlin.behavior.logging.SimpleLogRecordProcessorBehavior
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

internal class LoggerProviderConfigDslImplTest {

    @Test
    fun processorStartsUnset() {
        assertTrue(LoggerProviderConfigDslImpl().toBehavior().processors.isEmpty())
    }

    @Test
    fun processorCallSetsProcessors() {
        val dsl = LoggerProviderConfigDslImpl().apply {
            processor {
                simple {
                    exporter {
                        console()
                    }
                }
            }
            processor {
                batch {
                    exporter {
                        console()
                    }
                }
            }
        }

        assertEquals(
            LoggerProviderBehavior(
                processors = listOf(
                    LogRecordProcessorBehavior(
                        simple = SimpleLogRecordProcessorBehavior(
                            exporter = LogRecordExporterBehavior(ConsoleExporterBehavior())
                        )
                    ),
                    LogRecordProcessorBehavior(
                        batch = BatchLogRecordProcessorBehavior(
                            exporter = LogRecordExporterBehavior(ConsoleExporterBehavior())
                        )
                    ),
                )
            ),
            dsl.toBehavior(),
        )
    }

    @Test
    fun limitsCallSetsLimits() {
        val dsl = LoggerProviderConfigDslImpl().apply {
            limits {
                attributeCountLimit = 100
                attributeValueLengthLimit = 200
            }
        }
        assertEquals(
            LoggerProviderBehavior(
                logRecordLimits = LogRecordLimitsBehavior(
                    attributeCountLimit = 100,
                    attributeValueLengthLimit = 200
                )
            ),
            dsl.toBehavior(),
        )
    }
}
