package io.opentelemetry.kotlin.resource

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotSame
import kotlin.test.assertSame
import kotlin.test.assertTrue

internal class EntityMergeTest {

    private val current = EntityImpl(
        type = "service",
        schemaUrl = "https://example.com/schema",
        id = mapOf("service.name" to "checkout", "service.instance.id" to "instance-1"),
        description = mapOf("service.version" to "1.0", "region" to "west"),
    )

    @Test
    fun testMatchingIdentityAllowsDifferentDescriptionsAndAttributeOrder() {
        val new = entity(
            id = current.id.entries.reversed().associate { it.toPair() },
            description = mapOf("service.version" to "2.0"),
        )

        assertTrue(canMerge(current, new))
        assertTrue(canMerge(new, current))
    }

    @Test
    fun testDifferentTypeCannotMerge() {
        assertCannotMerge(entity(type = "host"))
    }

    @Test
    fun testDifferentSchemaCannotMerge() {
        assertCannotMerge(entity(schemaUrl = "https://example.com/other-schema"))
        assertCannotMerge(entity(schemaUrl = null))
    }

    @Test
    fun testAbsentSchemasCanMerge() {
        assertTrue(canMerge(entity(schemaUrl = null), entity(schemaUrl = null)))
        assertFalse(canMerge(entity(schemaUrl = null), entity(schemaUrl = "")))
    }

    @Test
    fun testDifferentIdentifyingAttributesCannotMerge() {
        assertCannotMerge(entity(id = current.id + ("service.name" to "payments")))
        assertCannotMerge(entity(id = current.id - "service.instance.id"))
        assertCannotMerge(entity(id = current.id + ("extra.id" to "value")))
        assertCannotMerge(entity(id = mapOf("different.key" to "checkout")))
    }

    @Test
    fun testByteArrayIdentityUsesContentEquality() {
        val first = entity(id = mapOf("host.id" to byteArrayOf(1, 2, 3)))
        val matching = entity(id = mapOf("host.id" to byteArrayOf(1, 2, 3)))
        val different = entity(id = mapOf("host.id" to byteArrayOf(1, 2, 4)))

        assertTrue(canMerge(first, matching))
        assertFalse(canMerge(first, different))
        assertEquals("2.0", merge(first, matching).description["service.version"])
    }

    @Test
    fun testMergeUnionsDescriptionsWithNewValuesTakingPrecedence() {
        val new = entity(description = mapOf("service.version" to "2.0", "zone" to "west-1"))

        val merged = merge(current, new)

        assertEquals(current.type, merged.type)
        assertEquals(current.schemaUrl, merged.schemaUrl)
        assertEquals(current.id, merged.id)
        assertEquals(
            mapOf("service.version" to "2.0", "region" to "west", "zone" to "west-1"),
            merged.description,
        )
        assertNotSame(current, merged)
        assertNotSame(new, merged)
        assertEquals(mapOf("service.version" to "1.0", "region" to "west"), current.description)
        assertEquals(mapOf("service.version" to "2.0", "zone" to "west-1"), new.description)
    }

    @Test
    fun testMergeWithEmptyDescriptions() {
        assertEquals(current.description, merge(current, entity(description = emptyMap())).description)
        assertEquals(current.description, merge(entity(description = emptyMap()), current).description)
        assertTrue(merge(entity(description = emptyMap()), entity(description = emptyMap())).description.isEmpty())
    }

    @Test
    fun testMergeSameEntity() {
        val merged = merge(current, current)
        assertEquals(current.id, merged.id)
        assertEquals(current.description, merged.description)
    }

    private fun assertCannotMerge(new: Entity) {
        assertFalse(canMerge(current, new))
        assertFalse(canMerge(new, current))
        assertSame(current, merge(current, new))
        assertSame(new, merge(new, current))
    }

    private fun entity(
        type: String = current.type,
        schemaUrl: String? = current.schemaUrl,
        id: Map<String, Any> = current.id,
        description: Map<String, Any> = mapOf("service.version" to "2.0"),
    ): Entity = FakeEntity(type, schemaUrl, id, description)
}
