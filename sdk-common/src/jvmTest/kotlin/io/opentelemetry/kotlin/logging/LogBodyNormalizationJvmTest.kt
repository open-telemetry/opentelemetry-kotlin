package io.opentelemetry.kotlin.logging

import io.opentelemetry.kotlin.attributes.AnyValue
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

internal class LogBodyNormalizationJvmTest {

    @Test
    fun testFloatArrayDecimalAndSpecialValuesArePreserved() {
        val body = assertIs<AnyValue.ListValue>(normalizeLogBody(floatArrayOf(1.1f, Float.NaN, -0.0f)))
        assertEquals(1.1, assertIs<AnyValue.DoubleValue>(body.value[0]).value)
        assertTrue(assertIs<AnyValue.DoubleValue>(body.value[1]).value.isNaN())
        assertEquals((-0.0).toBits(), assertIs<AnyValue.DoubleValue>(body.value[2]).value.toBits())
    }

    @Test
    fun testIntegralTypesAreWidened() {
        assertEquals(5L, normalizeLogBody(5))
        assertEquals(5L, normalizeLogBody(5.toShort()))
        assertEquals(5L, normalizeLogBody(5.toByte()))
    }

    @Test
    fun testNestedIntegralTypesAreWidened() {
        val expected = AnyValue.ListValue(
            listOf(AnyValue.LongValue(1), AnyValue.LongValue(2), AnyValue.LongValue(3))
        )
        assertEquals(expected, normalizeLogBody(listOf(1, 2.toShort(), 3.toByte())))
    }
}
