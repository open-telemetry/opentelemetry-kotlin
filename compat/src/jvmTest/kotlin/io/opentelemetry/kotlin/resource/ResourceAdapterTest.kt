package io.opentelemetry.kotlin.resource

import io.opentelemetry.api.common.AttributeKey
import io.opentelemetry.kotlin.aliases.OtelJavaResource
import io.opentelemetry.kotlin.attributes.AnyValue
import io.opentelemetry.kotlin.error.SdkError
import io.opentelemetry.kotlin.error.SdkErrorHandler
import io.opentelemetry.kotlin.error.SdkErrorSeverity
import io.opentelemetry.kotlin.error.setProcessSdkErrorHandler
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

internal class ResourceAdapterTest {

    private val errors = mutableListOf<SdkError>()

    @Before
    fun setUp() {
        setProcessSdkErrorHandler(null)
        check(setProcessSdkErrorHandler(SdkErrorHandler { errors += it }))
    }

    @After
    fun tearDown() {
        setProcessSdkErrorHandler(null)
    }

    @Test
    fun testResourceAdapter() {
        val schemaUrl = "https://example.com/schema"
        val impl = OtelJavaResource.builder().put("key", "value").setSchemaUrl(schemaUrl).build()
        val adapter = ResourceAdapter(impl)
        assertEquals(mapOf("key" to "value"), adapter.attributes)
        assertEquals(schemaUrl, adapter.schemaUrl)

        val newResource = adapter.asNewResource {
            this.attributes["extra"] = "value"
        }
        assertEquals(mapOf("key" to "value", "extra" to "value"), newResource.attributes)
    }

    @Test
    fun testMerge() {
        val noSchema = ResourceAdapter(OtelJavaResource.builder().build())
        val base = ResourceAdapter(
            OtelJavaResource.builder().put("a", "1").put("shared", "base")
                .setSchemaUrl("https://base.com").build()
        )
        val other = ResourceAdapter(
            OtelJavaResource.builder().put("b", "2").put("shared", "other")
                .setSchemaUrl("https://other.com").build()
        )

        val merged = base.merge(other)
        val error = errors.single()
        assertTrue(error is SdkError.ApiMisuse)
        assertEquals("Resource.merge", (error as SdkError.ApiMisuse).api)
        assertEquals(SdkErrorSeverity.WARNING, error.severity)
        assertEquals(
            "Conflicting schema URLs 'https://base.com' and 'https://other.com', using 'https://other.com'.",
            error.message,
        )
        errors.clear()

        assertEquals("1", merged.attributes["a"])
        assertEquals("2", merged.attributes["b"])
        assertEquals("other", merged.attributes["shared"])
        assertEquals("https://other.com", merged.schemaUrl)

        assertNull(noSchema.merge(noSchema).schemaUrl)
        assertEquals("https://other.com", noSchema.merge(other).schemaUrl)
        assertEquals("https://base.com", base.merge(noSchema).schemaUrl)
        assertEquals(emptyList<SdkError>(), errors)
    }

    @Test
    fun testMergeEmptySchemaUrlReportsNothing() {
        val empty = ResourceAdapter(OtelJavaResource.builder().setSchemaUrl("").build())
        val schema = ResourceAdapter(OtelJavaResource.builder().setSchemaUrl("https://base.com").build())
        empty.merge(schema)
        schema.merge(empty)
        assertEquals(emptyList<SdkError>(), errors)
    }

    @Test
    fun testMergeTreatsEmptySchemaUrlAsUnset() {
        fun resource(schemaUrl: String?) = ResourceAdapter(
            OtelJavaResource.builder().apply { schemaUrl?.let(::setSchemaUrl) }.build()
        )
        val base = "https://base.com"
        val other = "https://other.com"

        // an empty URL on the updating resource keeps the existing URL
        assertEquals(base, resource(base).merge(resource("")).schemaUrl)
        // an empty URL on the existing resource adopts the updating URL
        assertEquals(other, resource("").merge(resource(other)).schemaUrl)
        // null and empty mixed with null behave the same way
        assertEquals(base, resource(base).merge(resource(null)).schemaUrl)
        assertEquals(other, resource(null).merge(resource(other)).schemaUrl)
        assertNull(resource(null).merge(resource("")).schemaUrl)
        assertTrue(resource("").merge(resource("")).schemaUrl.isNullOrEmpty())
        assertTrue(resource("").merge(resource(null)).schemaUrl.isNullOrEmpty())
        assertEquals(emptyList<SdkError>(), errors)
    }

    @Test
    fun testAsNewResource() {
        val impl = OtelJavaResource.builder()
            .put("str", "hello")
            .put("long", 42L)
            .put("double", 3.14)
            .put("bool", true)
            .put(AttributeKey.stringArrayKey("strList"), listOf("a", "b"))
            .put(AttributeKey.longArrayKey("longList"), listOf(1L, 2L))
            .put(AttributeKey.doubleArrayKey("doubleList"), listOf(1.0, 2.0))
            .put(AttributeKey.booleanArrayKey("boolList"), listOf(true, false))
            .build()

        val result = ResourceAdapter(impl).asNewResource {}
        val attrs = result.attributes
        assertEquals("hello", attrs["str"])
        assertEquals(42L, attrs["long"])
        assertEquals(3.14, attrs["double"])
        assertEquals(true, attrs["bool"])
        assertEquals(listOf("a", "b"), attrs["strList"])
        assertEquals(listOf(1L, 2L), attrs["longList"])
        assertEquals(listOf(1.0, 2.0), attrs["doubleList"])
        assertEquals(listOf(true, false), attrs["boolList"])
    }

    @Test
    fun testAsNewResourceWithAnyValue() {
        val base = ResourceAdapter(OtelJavaResource.builder().put("str", "hello").build())

        val result = base.asNewResource {
            attributes["any"] = AnyValue.LongValue(3)
            attributes["map"] = AnyValue.MapValue(mapOf("k" to AnyValue.LongValue(1)))
            attributes["bytes"] = byteArrayOf(1, 2)
        }

        val attrs = result.attributes
        assertEquals("hello", attrs["str"])
        // Flattened to a long rather than serialized via AnyValue.toString().
        assertEquals(3L, attrs["any"])
        assertEquals(AnyValue.MapValue(mapOf("k" to AnyValue.LongValue(1))), attrs["map"])
        assertEquals(AnyValue.BytesValue(byteArrayOf(1, 2)), attrs["bytes"])
    }

    @Test
    fun testEquality() {
        fun create(value: String, schemaUrl: String? = "https://example.com") = ResourceAdapter(
            OtelJavaResource.builder()
                .put("key", value)
                .put(AttributeKey.longArrayKey("list"), listOf(1L, 2L))
                .apply { schemaUrl?.let(::setSchemaUrl) }
                .build()
        )

        val resource = create("value")
        assertEquals(resource, create("value"))
        assertEquals(resource.hashCode(), create("value").hashCode())
        assertNotEquals(resource, create("other"))
        assertNotEquals(resource, create("value", schemaUrl = null))

        // spans from the same provider must collapse into a single group for export
        val groups = List(3) { create("value") }.groupBy { it }
        assertEquals(1, groups.size)
    }

    @Test
    fun testMergePreservesTypes() {
        val base = ResourceAdapter(OtelJavaResource.builder().put("long", 42L).build())
        val other = ResourceAdapter(
            OtelJavaResource.builder()
                .put("double", 42.0)
                .put(AttributeKey.doubleArrayKey("doubleList"), listOf(1.0, 2.0))
                .build()
        )

        val merged = base.merge(other)
        assertEquals(42L, merged.attributes["long"])
        assertEquals(42.0, merged.attributes["double"])
        assertEquals(listOf(1.0, 2.0), merged.attributes["doubleList"])
    }

    @Test
    fun testEmptyKeysAreDropped() {
        val base = ResourceAdapter(OtelJavaResource.builder().put("key", "value").build())
        val mutated = base.asNewResource {
            attributes[""] = "ignored"
        }
        assertEquals(mapOf("key" to "value"), mutated.attributes)

        val other = ResourceImplForTest(mapOf("" to "ignored", "other" to "kept"))
        assertEquals(mapOf("key" to "value", "other" to "kept"), base.merge(other).attributes)
    }

    private class ResourceImplForTest(override val attributes: Map<String, Any>) : Resource {
        override val schemaUrl: String? = null
        override fun asNewResource(action: MutableResource.() -> Unit): Resource = this
        override fun merge(other: Resource): Resource = this
    }
}
