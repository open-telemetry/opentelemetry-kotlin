package io.opentelemetry.kotlin.config.dsl

import io.opentelemetry.kotlin.attributes.AnyValue
import io.opentelemetry.kotlin.behavior.ResourceBehavior
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

internal class ResourceConfigDslImplTest {

    @Test
    fun startsUnset() {
        assertEquals(ResourceBehavior(), ResourceConfigDslImpl().toBehavior())
    }

    @Test
    fun mapsServiceNameSchemaAndAttributes() {
        val dsl = ResourceConfigDslImpl().apply {
            serviceName = "checkout"
            resource(schemaUrl = "https://example.com/schema") {
                setStringAttribute("service.namespace", "shop")
                setLongAttribute("service.instance.id", 42)
            }
        }

        assertEquals(
            ResourceBehavior(
                serviceName = "checkout",
                schemaUrl = "https://example.com/schema",
                attributes = mapOf(
                    "service.namespace" to "shop",
                    "service.instance.id" to 42L,
                ),
            ),
            dsl.toBehavior(),
        )
    }

    @Test
    fun mapValuesAreCopied() {
        val attributes = mutableMapOf<String, Any>("service.namespace" to "shop")
        val dsl = ResourceConfigDslImpl()
        dsl.resource(attributes)
        attributes["service.namespace"] = "changed"

        assertEquals(mapOf("service.namespace" to "shop"), dsl.toBehavior().attributes)
    }

    @Test
    fun mapValuesUseAttributeTypesAndDefensiveCopies() {
        val bytes = byteArrayOf(1, 2)
        val names = mutableListOf("a", "b")
        val dsl = ResourceConfigDslImpl()
        dsl.resource(mapOf("count" to 3L, "bytes" to bytes, "names" to names))
        bytes[0] = 9
        names[0] = "changed"

        val attributes = dsl.toBehavior().attributes
        assertEquals(3L, attributes?.get("count"))
        assertEquals(listOf("a", "b"), attributes?.get("names"))
        assertEquals(listOf<Byte>(1, 2), (attributes?.get("bytes") as ByteArray).toList())
    }

    @Test
    fun anyValuesAreCopiedRecursively() {
        val bytes = byteArrayOf(1, 2)
        val list = mutableListOf<AnyValue>(AnyValue.BytesValue(bytes))
        val value = AnyValue.MapValue(mutableMapOf("nested" to AnyValue.ListValue(list)))
        val dsl = ResourceConfigDslImpl()
        dsl.resource(mapOf("any" to value))
        bytes[0] = 9
        list.clear()

        assertEquals(
            AnyValue.MapValue(
                mapOf("nested" to AnyValue.ListValue(listOf(AnyValue.BytesValue(byteArrayOf(1, 2)))))
            ),
            dsl.toBehavior().attributes?.get("any"),
        )
    }

    @Test
    fun cyclicListIsTruncatedAndConfigurationContinues() {
        val items = mutableListOf<AnyValue>()
        val cyclic = AnyValue.ListValue(items)
        items.add(cyclic)

        val dsl = ResourceConfigDslImpl().apply {
            resource {
                setAnyValueAttribute("cyclic", cyclic)
                setStringAttribute("service.namespace", "shop")
            }
            serviceName = "checkout"
        }

        val behavior = dsl.toBehavior()
        assertEquals(AnyValue.ListValue(listOf(AnyValue.NullValue)), behavior.attributes?.get("cyclic"))
        assertEquals("shop", behavior.attributes?.get("service.namespace"))
        assertEquals("checkout", behavior.serviceName)
    }

    @Test
    fun indirectCyclePreservesSiblingValues() {
        val entries = mutableMapOf<String, AnyValue>()
        val cyclic = AnyValue.MapValue(entries)
        val sibling = AnyValue.LongValue(42)
        entries["items"] = AnyValue.ListValue(listOf(cyclic, sibling))

        val dsl = ResourceConfigDslImpl()
        dsl.resource(mapOf("any" to cyclic))

        assertEquals(
            AnyValue.MapValue(mapOf("items" to AnyValue.ListValue(listOf(AnyValue.NullValue, sibling)))),
            dsl.toBehavior().attributes?.get("any"),
        )
    }

    @Test
    fun deeplyNestedListsAreTruncated() {
        var value: AnyValue = AnyValue.StringValue("leaf")
        repeat(100) { value = AnyValue.ListValue(listOf(value)) }

        val dsl = ResourceConfigDslImpl()
        dsl.resource { setAnyValueAttribute("deep", value) }

        var result = assertIs<AnyValue.ListValue>(dsl.toBehavior().attributes?.get("deep")).value.single()
        while (result is AnyValue.ListValue) {
            result = result.value.single()
        }
        assertEquals(AnyValue.NullValue, result)
    }

    @Test
    fun serviceNameTakesPrecedenceOverAttribute() {
        val dsl = ResourceConfigDslImpl().apply {
            resource(mapOf("service.name" to "from-attributes"))
            serviceName = "from-property"
        }

        assertEquals("from-property", dsl.toBehavior().serviceName)
        assertEquals("from-attributes", dsl.toBehavior().attributes?.get("service.name"))
    }

    @Test
    fun emptyKeysAreIgnored() {
        val dsl = ResourceConfigDslImpl().apply {
            resource(mapOf("" to "ignored", "key" to "value"))
        }
        assertEquals(mapOf("key" to "value"), dsl.toBehavior().attributes)
    }
}
