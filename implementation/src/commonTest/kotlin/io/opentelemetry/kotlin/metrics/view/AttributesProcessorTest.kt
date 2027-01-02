package io.opentelemetry.kotlin.metrics.view

import io.opentelemetry.kotlin.attributes.AttributeValue
import io.opentelemetry.kotlin.attributes.AttributesModel
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

internal class AttributesProcessorTest {

    @Test
    fun `AllowList retains matching keys`() {
        val processor = AttributesProcessor.AllowList(setOf("a", "b"))
        val input = AttributesModel().apply {
            setStringAttribute("a", "x")
            setStringAttribute("b", "y")
            setStringAttribute("c", "z")
        }
        val output = processor.process(input)

        assertEquals(2, output.typedAttributes.size)
        assertEquals("x", (output.typedAttributes["a"] as AttributeValue.Str).value)
        assertEquals("y", (output.typedAttributes["b"] as AttributeValue.Str).value)
        assertTrue("c" !in output.typedAttributes)
    }

    @Test
    fun `ExcludeList drops matching keys`() {
        val processor = AttributesProcessor.ExcludeList(setOf("b"))
        val input = AttributesModel().apply {
            setStringAttribute("a", "x")
            setStringAttribute("b", "y")
            setStringAttribute("c", "z")
        }
        val output = processor.process(input)

        assertEquals(2, output.typedAttributes.size)
        assertTrue("a" in output.typedAttributes)
        assertTrue("c" in output.typedAttributes)
        assertTrue("b" !in output.typedAttributes)
    }

    @Test
    fun `AllowList preserves an empty input`() {
        val processor = AttributesProcessor.AllowList(setOf("a"))
        val input = AttributesModel()
        val output = processor.process(input)

        assertEquals(0, output.typedAttributes.size)
    }

    @Test
    fun `ExcludeList on an empty input returns an empty map`() {
        val processor = AttributesProcessor.ExcludeList(setOf("a"))
        val input = AttributesModel()
        val output = processor.process(input)

        assertEquals(0, output.typedAttributes.size)
    }

    @Test
    fun `AllowList with empty keys rejects everything`() {
        val processor = AttributesProcessor.AllowList(emptySet())
        val input = AttributesModel().apply {
            setStringAttribute("a", "x")
        }
        val output = processor.process(input)

        assertEquals(0, output.typedAttributes.size)
    }

    @Test
    fun `ExcludeList with empty keys preserves everything`() {
        val processor = AttributesProcessor.ExcludeList(emptySet())
        val input = AttributesModel().apply {
            setStringAttribute("a", "x")
        }
        val output = processor.process(input)

        assertEquals(1, output.typedAttributes.size)
        assertEquals("x", (output.typedAttributes["a"] as AttributeValue.Str).value)
    }

    @Test
    fun `AllowList ignores mutations to the caller-supplied key set after construction`() {
        val keys = mutableSetOf("a")
        val processor = AttributesProcessor.AllowList(keys)
        val input = AttributesModel().apply {
            setStringAttribute("a", "x")
            setStringAttribute("b", "y")
        }
        val output = processor.process(input)

        assertEquals(1, output.typedAttributes.size)
        assertEquals("x", (output.typedAttributes["a"] as AttributeValue.Str).value)

        keys.add("b")
        assertEquals(1, output.typedAttributes.size)
        assertTrue("b" !in output.typedAttributes)
    }

    @Test
    fun `AllowList and ExcludeList with the same keys are not equal`() {
        val keys = setOf("k")
        val allow = AttributesProcessor.AllowList(keys)
        val exclude = AttributesProcessor.ExcludeList(keys)

        assertTrue(allow != exclude)
    }

    @Test
    fun `AllowList does not retain the input attributes map reference`() {
        val input = AttributesModel().apply {
            setStringAttribute("a", "x")
        }
        val processor = AttributesProcessor.AllowList(setOf("a"))
        val output = processor.process(input)

        assertTrue(input.typedAttributes !== output.typedAttributes)
    }
}
