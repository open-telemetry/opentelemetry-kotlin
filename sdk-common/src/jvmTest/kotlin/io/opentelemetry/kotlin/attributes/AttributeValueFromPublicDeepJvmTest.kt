package io.opentelemetry.kotlin.attributes

import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * JVM-only stress test: [AttributeValue.fromPublic]'s raw map and collection conversion used to
 * recurse over the whole input, so this depth would throw [StackOverflowError]. The iterative
 * conversion must not. Kept out of the common source set because the deep value exceeds the
 * per-test timeouts of the JS and native legs.
 */
internal class AttributeValueFromPublicDeepJvmTest {

    @Test
    fun testDeepAcyclicRawListDoesNotOverflowTheStackInFromPublic() {
        val depth = 20_000
        var raw: Any = "leaf"
        repeat(depth) { raw = listOf(raw) }
        val attribute = AttributeValue.fromPublic(raw) as AttributeValue.Value
        var observed = attribute.value
        var levels = 0
        while (observed is AnyValue.ListValue) {
            observed = observed.value.single()
            levels++
        }
        assertEquals(depth, levels)
        assertEquals(AnyValue.StringValue("leaf"), observed)
    }

    @Test
    fun testDeepAcyclicRawMapDoesNotOverflowTheStackInFromPublic() {
        val depth = 20_000
        var raw: Any = "leaf"
        repeat(depth) { raw = mapOf("k" to raw) }
        val attribute = AttributeValue.fromPublic(raw) as AttributeValue.Value
        var observed = attribute.value
        var levels = 0
        while (observed is AnyValue.MapValue) {
            observed = observed.value.getValue("k")
            levels++
        }
        assertEquals(depth, levels)
        assertEquals(AnyValue.StringValue("leaf"), observed)
    }
}
