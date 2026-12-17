package io.opentelemetry.kotlin.metrics.view

import io.opentelemetry.kotlin.attributes.AttributesModel
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertSame

internal class AttributesProcessorTest {

    private val attributes = AttributesModel().apply {
        setStringAttribute("http.method", "GET")
        setLongAttribute("http.status_code", 200)
        setStringAttribute("http.route", "/users")
    }

    @Test
    fun `noop keeps every attribute`() {
        assertSame(attributes, AttributesProcessor.Noop.process(attributes))
    }

    @Test
    fun `allow list keeps only listed attributes`() {
        val processed = AttributesProcessor.AllowList(setOf("http.method", "http.route"))
            .process(attributes)

        assertEquals(
            mapOf(
                "http.method" to attributes.typedAttributes.getValue("http.method"),
                "http.route" to attributes.typedAttributes.getValue("http.route"),
            ),
            processed.typedAttributes,
        )
    }

    @Test
    fun `allow list with no keys drops every attribute`() {
        assertEquals(
            emptyMap(),
            AttributesProcessor.AllowList(emptySet()).process(attributes).typedAttributes,
        )
    }

    @Test
    fun `exclude list removes only listed attributes`() {
        val processed = AttributesProcessor.ExcludeList(setOf("http.status_code"))
            .process(attributes)

        assertEquals(
            mapOf(
                "http.method" to attributes.typedAttributes.getValue("http.method"),
                "http.route" to attributes.typedAttributes.getValue("http.route"),
            ),
            processed.typedAttributes,
        )
    }

    @Test
    fun `exclude list with no keys keeps every attribute`() {
        assertEquals(
            attributes.typedAttributes,
            AttributesProcessor.ExcludeList(emptySet()).process(attributes).typedAttributes,
        )
    }

    @Test
    fun `processing does not modify the source attributes`() {
        val expected = attributes.typedAttributes

        AttributesProcessor.AllowList(setOf("http.method")).process(attributes)
        AttributesProcessor.ExcludeList(setOf("http.method")).process(attributes)

        assertEquals(expected, attributes.typedAttributes)
    }

    @Test
    fun `keys are matched exactly`() {
        assertEquals(
            emptyMap(),
            AttributesProcessor.AllowList(setOf("HTTP.METHOD")).process(attributes).typedAttributes,
        )
    }

    @Test
    fun `allow and exclude lists snapshot keys at construction`() {
        val allowKeys = mutableSetOf("http.method")
        val allow = AttributesProcessor.AllowList(allowKeys)
        allowKeys += "http.route"
        assertEquals(AttributesProcessor.AllowList(setOf("http.method")), allow)
        assertEquals(setOf("http.method"), allow.process(attributes).typedAttributes.keys)
        val excludeKeys = mutableSetOf("http.method")
        val exclude = AttributesProcessor.ExcludeList(excludeKeys)
        excludeKeys += "http.status_code"
        assertEquals(AttributesProcessor.ExcludeList(setOf("http.method")), exclude)
        assertEquals(setOf("http.status_code", "http.route"), exclude.process(attributes).typedAttributes.keys)
    }
}
