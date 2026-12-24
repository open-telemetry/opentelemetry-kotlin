package io.opentelemetry.kotlin.attributes

import java.math.BigDecimal
import java.math.BigInteger
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Covers number types that don't exist, or can't be distinguished at runtime, on JS.
 */
internal class AttributeValueJvmTest {

    @Test
    fun testFromPublicNarrowIntegers() {
        assertEquals(AttributeValue.Long(5), AttributeValue.fromPublic(5.toByte()))
        assertEquals(AttributeValue.LongList(listOf(1, 2)), AttributeValue.fromPublic(listOf(1, 2L)))
    }

    @Test
    fun testFromPublicFloatArray() {
        assertEquals(AttributeValue.DoubleList(listOf(1.1, 42.0)), AttributeValue.fromPublic(floatArrayOf(1.1f, 42.0f)))
    }

    @Test
    fun testFromPublicOtherNumbers() {
        val big = BigInteger.ONE.shiftLeft(70)
        assertEquals(AttributeValue.Str("42.00"), AttributeValue.fromPublic(BigDecimal("42.00")))
        assertEquals(AttributeValue.Str("1180591620717411303424"), AttributeValue.fromPublic(big))
        assertEquals(
            AttributeValue.Value(AnyValue.ListValue(listOf(AnyValue.StringValue(big.toString())))),
            AttributeValue.fromPublic(listOf(big))
        )
    }
}
