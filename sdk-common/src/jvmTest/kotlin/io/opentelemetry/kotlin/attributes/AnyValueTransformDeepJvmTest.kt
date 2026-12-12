package io.opentelemetry.kotlin.attributes

import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * JVM-only stress test: a recursive traversal of this depth would throw [StackOverflowError], the
 * iterative one must not. Kept out of the common source set because the deep value exceeds the
 * per-test timeouts of the JS and native legs.
 */
internal class AnyValueTransformDeepJvmTest {

    @Test
    fun testDeepAcyclicValueDoesNotOverflowTheStackAboveDefaultDepth() {
        val depth = 20_000
        var value: AnyValue = AnyValue.StringValue("leaf")
        repeat(depth) { value = AnyValue.ListValue(listOf(value)) }
        val transformed = value.transform(maxDepth = depth + 1)
        var observed = transformed
        var levels = 0
        while (observed is AnyValue.ListValue) {
            observed = observed.value.single()
            levels++
        }
        assertEquals(depth, levels)
        assertEquals(AnyValue.StringValue("leaf"), observed)
    }

    @Test
    fun testDeepAcyclicMapDoesNotOverflowTheStackAboveDefaultDepth() {
        val depth = 20_000
        var value: AnyValue = AnyValue.StringValue("leaf")
        repeat(depth) { value = AnyValue.MapValue(mapOf("k" to value)) }
        val transformed = value.transform(maxDepth = depth + 1)
        var observed = transformed
        var levels = 0
        while (observed is AnyValue.MapValue) {
            observed = observed.value.getValue("k")
            levels++
        }
        assertEquals(depth, levels)
        assertEquals(AnyValue.StringValue("leaf"), observed)
    }
}
