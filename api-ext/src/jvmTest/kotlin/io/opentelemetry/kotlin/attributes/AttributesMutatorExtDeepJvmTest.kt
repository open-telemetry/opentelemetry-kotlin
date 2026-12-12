package io.opentelemetry.kotlin.attributes

import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * JVM-only stress test: the raw map and collection conversion inside [AttributesMutator.setAttributes]
 * used to recurse over the whole input before the receiving setter applied its depth limit, so this
 * depth would throw [StackOverflowError]. The iterative conversion must not. Kept out of the common
 * source set because the deep value exceeds the per-test timeouts of the JS and native legs.
 */
internal class AttributesMutatorExtDeepJvmTest {

    @Test
    fun testDeepAcyclicRawListDoesNotOverflowTheStackOnConversion() {
        val depth = 20_000
        var raw: Any = "leaf"
        repeat(depth) { raw = listOf(raw) }
        val mutator = FakeAttributesMutator()
        mutator.setAttributes(mapOf("deep" to raw))
        var observed = mutator.attributes["deep"]
        var levels = 0
        while (observed is AnyValue.ListValue) {
            observed = observed.value.single()
            levels++
        }
        assertEquals(depth, levels)
        assertEquals(AnyValue.StringValue("leaf"), observed)
    }

    @Test
    fun testDeepAcyclicRawMapDoesNotOverflowTheStackOnConversion() {
        val depth = 20_000
        var raw: Any = "leaf"
        repeat(depth) { raw = mapOf("k" to raw) }
        val mutator = FakeAttributesMutator()
        mutator.setAttributes(mapOf("deep" to raw))
        var observed = mutator.attributes["deep"]
        var levels = 0
        while (observed is AnyValue.MapValue) {
            observed = observed.value.getValue("k")
            levels++
        }
        assertEquals(depth, levels)
        assertEquals(AnyValue.StringValue("leaf"), observed)
    }
}
