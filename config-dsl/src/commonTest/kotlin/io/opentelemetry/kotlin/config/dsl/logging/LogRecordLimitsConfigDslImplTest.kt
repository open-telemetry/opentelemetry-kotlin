package io.opentelemetry.kotlin.config.dsl.logging

import io.opentelemetry.kotlin.behavior.logging.LogRecordLimitsBehavior
import kotlin.test.Test
import kotlin.test.assertEquals

internal class LogRecordLimitsConfigDslImplTest {

    @Test
    fun everyLimitStartsUnset() {
        assertEquals(LogRecordLimitsBehavior(), LogRecordLimitsConfigDslImpl().toBehavior())
    }

    @Test
    fun mapsEveryConfiguredLimit() {
        val dsl = LogRecordLimitsConfigDslImpl().apply {
            attributeCountLimit = 64
            attributeValueLengthLimit = 256
            attributeValueDepthLimit = 16
        }

        assertEquals(
            LogRecordLimitsBehavior(
                attributeCountLimit = 64,
                attributeValueLengthLimit = 256,
                attributeValueDepthLimit = 16,
            ),
            dsl.toBehavior(),
        )
    }

    @Test
    fun preservesALimitOfZero() {
        val dsl = LogRecordLimitsConfigDslImpl().apply {
            attributeCountLimit = 0
            attributeValueDepthLimit = 0
        }

        assertEquals(0, dsl.toBehavior().attributeCountLimit)
        assertEquals(0, dsl.toBehavior().attributeValueDepthLimit)
    }

    @Test
    fun leavesNegativeLimitsUnset() {
        val dsl = LogRecordLimitsConfigDslImpl().apply {
            attributeCountLimit = -1
            attributeValueLengthLimit = -1
            attributeValueDepthLimit = -1
        }

        assertEquals(LogRecordLimitsBehavior(), dsl.toBehavior())
    }
}
