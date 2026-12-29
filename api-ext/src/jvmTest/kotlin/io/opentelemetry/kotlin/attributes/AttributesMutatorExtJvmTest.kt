package io.opentelemetry.kotlin.attributes

import java.math.BigDecimal
import java.math.BigInteger
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Covers number types that don't exist, or can't be distinguished at runtime, on JS.
 */
internal class AttributesMutatorExtJvmTest {

    @Test
    fun `narrower integers are widened to longs`() {
        assertEquals(5L, record(5))
        assertEquals(5L, record(5.toShort()))
        assertEquals(5L, record(5.toByte()))
        assertEquals(listOf(1L, 2L, 3L), record(listOf(1, 2.toShort(), 3L)))
        assertEquals(listOf(1.0, 2.5), record(listOf(1, 2.5f)))
    }

    @Test
    fun `float arrays keep their decimal representation`() {
        assertEquals(listOf(1.1, 42.0), record(floatArrayOf(1.1f, 42.0f)))
        assertEquals(
            AnyValue.ListValue(listOf(AnyValue.ListValue(listOf(AnyValue.DoubleValue(1.1))))),
            record(listOf(floatArrayOf(1.1f)))
        )
    }

    @Test
    fun `numbers that may lose precision are recorded as strings`() {
        val big = BigInteger.ONE.shiftLeft(70)
        assertEquals("42.00", record(BigDecimal("42.00")))
        assertEquals("1180591620717411303424", record(big))
        assertEquals(
            AnyValue.ListValue(listOf(AnyValue.StringValue("42.00"), AnyValue.LongValue(1))),
            record(listOf(BigDecimal("42.00"), 1L))
        )
        assertEquals(
            AnyValue.MapValue(mapOf("k" to AnyValue.StringValue(big.toString()))),
            record(mapOf("k" to big))
        )
    }

    private fun record(value: Any): Any? =
        FakeAttributesMutator().apply { setAttribute("key", value) }.attributes["key"]
}
