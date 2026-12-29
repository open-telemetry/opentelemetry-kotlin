package io.opentelemetry.kotlin.logging

import io.opentelemetry.kotlin.attributes.AnyValue
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

internal class LogBodyNormalizationTest {

    @Test
    fun testScalarsArePreserved() {
        assertNull(normalizeLogBody(null))
        assertSame(AnyValue.NullValue, normalizeLogBody(AnyValue.NullValue))
        assertEquals("s", normalizeLogBody("s"))
        assertEquals(true, normalizeLogBody(true))
        assertEquals(5L, normalizeLogBody(5L))
        assertEquals(1.5, normalizeLogBody(1.5))
    }

    @Test
    fun testFloatIsWidened() {
        assertEquals(1.5, normalizeLogBody(1.5f))
    }

    @Test
    fun testDecimalFloatsArePreserved() {
        assertEquals(1.1, normalizeLogBody(1.1f))
        assertEquals(
            AnyValue.ListValue(listOf(AnyValue.DoubleValue(1.1))),
            normalizeLogBody(listOf(1.1f)),
        )
    }

    @Test
    fun testNaNAndNegativeZeroArePreserved() {
        assertTrue(assertIs<Double>(normalizeLogBody(Float.NaN)).isNaN())
        assertEquals((-0.0).toBits(), assertIs<Double>(normalizeLogBody(-0.0f)).toBits())
    }

    @Test
    fun testByteArrayIsCopied() {
        val bytes = byteArrayOf(1, 2)
        val observed = normalizeLogBody(bytes)
        bytes[0] = 9
        assertEquals(AnyValue.BytesValue(byteArrayOf(1, 2)), observed)
    }

    @Test
    fun testPrimitiveArraysAreCopied() {
        val ints = intArrayOf(1, 2)
        val floats = floatArrayOf(1.5f, 42.0f)
        val body = normalizeLogBody(mapOf("ints" to ints, "floats" to floats))
        ints[0] = 9
        floats[0] = 9.0f

        assertEquals(
            AnyValue.MapValue(
                mapOf(
                    "ints" to AnyValue.ListValue(listOf(AnyValue.LongValue(1), AnyValue.LongValue(2))),
                    "floats" to AnyValue.ListValue(listOf(AnyValue.DoubleValue(1.5), AnyValue.DoubleValue(42.0))),
                )
            ),
            body,
        )
    }

    @Test
    fun testCollectionsAndMapsAreConverted() {
        val body = mapOf(
            "list" to listOf("a", 1L, null),
            "array" to arrayOf<Any>(true, 2.5f),
            "set" to setOf(3L),
            "nested" to mapOf(1L to "one"),
        )
        val expected = AnyValue.MapValue(
            mapOf(
                "list" to AnyValue.ListValue(
                    listOf(AnyValue.StringValue("a"), AnyValue.LongValue(1), AnyValue.NullValue)
                ),
                "array" to AnyValue.ListValue(listOf(AnyValue.BoolValue(true), AnyValue.DoubleValue(2.5))),
                "set" to AnyValue.ListValue(listOf(AnyValue.LongValue(3))),
                "nested" to AnyValue.MapValue(mapOf("1" to AnyValue.StringValue("one"))),
            )
        )
        assertEquals(expected, normalizeLogBody(body))
    }

    @Test
    fun testMapKeyCollisionsKeepLastEntry() {
        val body = mapOf(1 to "numeric", "1" to "text")
        val expected = AnyValue.MapValue(mapOf("1" to AnyValue.StringValue("text")))
        assertEquals(expected, normalizeLogBody(body))
    }

    @Test
    fun testMapKeyCollisionsWithMultipleKeysKeepLastEntry() {
        val body = linkedMapOf<Any, String>(
            CollidingKey(1) to "first",
            CollidingKey(2) to "second",
            CollidingKey(3) to "third",
        )
        val expected = AnyValue.MapValue(mapOf("same" to AnyValue.StringValue("third")))
        assertEquals(expected, normalizeLogBody(body))
    }

    @Test
    fun testMutableCollectionsAreCopied() {
        val list = mutableListOf<Any>("a")
        val observed = normalizeLogBody(list)
        list.add("b")
        assertEquals(AnyValue.ListValue(listOf(AnyValue.StringValue("a"))), observed)
    }

    @Test
    fun testAnyValueIsDeepCopied() {
        val bytes = byteArrayOf(1)
        val values = mutableListOf<AnyValue>(AnyValue.BytesValue(bytes))
        val observed = normalizeLogBody(AnyValue.MapValue(mapOf("k" to AnyValue.ListValue(values))))
        bytes[0] = 9
        values.add(AnyValue.NullValue)

        val expected = AnyValue.MapValue(
            mapOf("k" to AnyValue.ListValue(listOf(AnyValue.BytesValue(byteArrayOf(1)))))
        )
        assertEquals(expected, observed)
    }

    @Test
    fun testOtherTypesUseToString() {
        val body = object {
            override fun toString(): String = "custom"
        }
        assertEquals("custom", normalizeLogBody(body))
        assertEquals(
            AnyValue.ListValue(listOf(AnyValue.StringValue("custom"))),
            normalizeLogBody(listOf(body))
        )
    }

    @Test
    fun testCyclicCollectionIsTruncated() {
        val list = mutableListOf<Any>("a")
        list.add(list)
        val expected = AnyValue.ListValue(listOf(AnyValue.StringValue("a"), AnyValue.NullValue))
        assertEquals(expected, normalizeLogBody(list))
    }

    @Test
    fun testDeepNestingIsTruncated() {
        var body: Any = "leaf"
        repeat(100) { body = listOf(body) }
        var observed = normalizeLogBody(body)
        var depth = 0
        while (observed is AnyValue.ListValue) {
            observed = observed.value.single()
            depth++
        }
        assertEquals(16, depth)
        assertSame(AnyValue.NullValue, observed)
    }

    @Test
    fun testPrimitiveArraysRespectBodyDepthLimitOnRepeatedNormalization() {
        val arrays = listOf(
            booleanArrayOf(true) to AnyValue.BoolValue(true),
            longArrayOf(1) to AnyValue.LongValue(1),
            intArrayOf(1) to AnyValue.LongValue(1),
            shortArrayOf(1) to AnyValue.LongValue(1),
            doubleArrayOf(1.5) to AnyValue.DoubleValue(1.5),
            floatArrayOf(1.5f) to AnyValue.DoubleValue(1.5),
            charArrayOf('a') to AnyValue.StringValue("a"),
        )
        arrays.forEach { (array, element) ->
            for (depth in 14..16) {
                var body: Any = array
                repeat(depth) { body = listOf(body) }
                var expected: AnyValue = when (depth) {
                    14 -> AnyValue.ListValue(listOf(element))
                    15 -> AnyValue.ListValue(listOf(AnyValue.NullValue))
                    else -> AnyValue.NullValue
                }
                repeat(depth) { expected = AnyValue.ListValue(listOf(expected)) }

                val normalized = normalizeLogBody(body)
                assertEquals(expected, normalized, "${array::class.simpleName} at depth $depth")
                assertEquals(normalized, normalizeLogBody(normalized), "Repeated normalization at depth $depth")
            }
        }
    }

    @Test
    fun testDeepNestingAcrossCollectionsAndAnyValueIsTruncated() {
        var value: AnyValue = AnyValue.StringValue("leaf")
        repeat(50) { value = AnyValue.ListValue(listOf(value)) }
        var body: Any = value
        repeat(10) { body = listOf(body) }
        var observed = normalizeLogBody(body)
        var depth = 0
        while (observed is AnyValue.ListValue) {
            observed = observed.value.single()
            depth++
        }
        assertEquals(16, depth)
        assertSame(AnyValue.NullValue, observed)
    }

    @Test
    fun testThrowingToStringPropagates() {
        val body = object {
            override fun toString(): String = error("boom")
        }
        assertFailsWith<IllegalStateException> { normalizeLogBody(body) }
    }

    private class CollidingKey(val id: Int) {
        override fun toString(): String = "same"
    }
}
