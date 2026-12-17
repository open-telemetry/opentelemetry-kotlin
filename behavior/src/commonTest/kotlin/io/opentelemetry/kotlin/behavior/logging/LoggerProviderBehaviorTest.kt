package io.opentelemetry.kotlin.behavior.logging

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

internal class LoggerProviderBehaviorTest {

    @Test
    fun logRecordLimitsStartUnset() {
        assertNull(LoggerProviderBehavior().logRecordLimits)
    }

    @Test
    fun mergesLogRecordLimitsWhenBothLayersSuppliedThem() {
        val merged = LoggerProviderBehavior(
            logRecordLimits = LogRecordLimitsBehavior(attributeCountLimit = 1, attributeValueLengthLimit = 3),
        ).mergeWith(
            LoggerProviderBehavior(logRecordLimits = LogRecordLimitsBehavior(attributeValueLengthLimit = 99)),
        )

        assertEquals(1, merged.logRecordLimits?.attributeCountLimit)
        assertEquals(99, merged.logRecordLimits?.attributeValueLengthLimit)
    }

    @Test
    fun processorStartsUnset() {
        assertTrue(LoggerProviderBehavior().processors.isEmpty())
    }

    @Test
    fun staysUnsetWhenNeitherLayerConfiguredProcessor() {
        assertTrue(LoggerProviderBehavior().mergeWith(LoggerProviderBehavior()).processors.isEmpty())
    }

    @Test
    fun adoptsProcessorFromWhicheverLayerSuppliedIt() {
        val processors = listOf(SimpleLogRecordProcessorBehavior())

        assertEquals(
            processors,
            LoggerProviderBehavior().mergeWith(LoggerProviderBehavior(processors = processors)).processors,
        )
        assertEquals(
            processors,
            LoggerProviderBehavior(processors = processors).mergeWith(LoggerProviderBehavior()).processors,
        )
    }
}
