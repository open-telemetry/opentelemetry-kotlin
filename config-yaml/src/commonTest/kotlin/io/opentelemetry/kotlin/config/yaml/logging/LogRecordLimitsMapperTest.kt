package io.opentelemetry.kotlin.config.yaml.logging

import io.opentelemetry.kotlin.behavior.logging.LogRecordLimitsBehavior
import io.opentelemetry.kotlin.config.schema.model.LogRecordLimits
import kotlin.test.Test
import kotlin.test.assertEquals

internal class LogRecordLimitsMapperTest {

    @Test
    fun mapsEveryLimit() {
        val limits = LogRecordLimits(
            attributeCountLimit = 64,
            attributeValueLengthLimit = 256,
            attributeValueDepthLimit = 12,
        )
        assertEquals(
            LogRecordLimitsBehavior(
                attributeCountLimit = 64,
                attributeValueLengthLimit = 256,
                attributeValueDepthLimit = 12,
            ),
            limits.toBehavior(),
        )
    }

    @Test
    fun leavesOmittedLimitsUnset() {
        assertEquals(LogRecordLimitsBehavior(), LogRecordLimits().toBehavior())
    }

    @Test
    fun preservesALimitOfZero() {
        val behavior = LogRecordLimits(attributeCountLimit = 0, attributeValueDepthLimit = 0).toBehavior()
        assertEquals(0, behavior.attributeCountLimit)
        assertEquals(0, behavior.attributeValueDepthLimit)
    }

    @Test
    fun leavesLimitsTheSpecDisallowsUnset() {
        val invalid = listOf(-1L, Int.MAX_VALUE.toLong() + 1, Long.MAX_VALUE)

        invalid.forEach { value ->
            val behavior = LogRecordLimits(
                attributeCountLimit = value,
                attributeValueLengthLimit = value,
                attributeValueDepthLimit = value,
            ).toBehavior()
            assertEquals(LogRecordLimitsBehavior(), behavior, "<$value> should not configure a limit")
        }
    }
}
