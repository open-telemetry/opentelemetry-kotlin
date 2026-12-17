package io.opentelemetry.kotlin.metrics.view

import io.opentelemetry.kotlin.attributes.AttributesModel
import kotlin.test.Test
import kotlin.test.assertEquals

internal class AttributesProcessorTest {
    class AllowList {
        @Test
        fun `filters attributes and preserves limits and drop count`() {
            var drops = 0
            val attributes = AttributesModel(
                attributeLimit = 2,
                attributeValueLengthLimit = 3,
                onDropped = { drops++ },
            ).apply {
                setStringAttribute("method", "GET")
                setLongAttribute("id", 42L)
                setLongAttribute("overflow", 1L)
            }

            val filtered = AttributesProcessor.AllowList(setOf("method")).process(attributes)

            assertEquals(mapOf("method" to "GET"), filtered.attributes)
            assertEquals(1, filtered.droppedAttributesCount)
            assertEquals(1, drops)
            filtered.setStringAttribute("route", "/orders")
            filtered.setLongAttribute("overflow", 2L)
            assertEquals(mapOf("method" to "GET", "route" to "/or"), filtered.attributes)
            assertEquals(2, filtered.droppedAttributesCount)
            assertEquals(2, drops)
            assertEquals(mapOf("method" to "GET", "id" to 42L), attributes.attributes)
            assertEquals(1, attributes.droppedAttributesCount)
        }
    }
}
