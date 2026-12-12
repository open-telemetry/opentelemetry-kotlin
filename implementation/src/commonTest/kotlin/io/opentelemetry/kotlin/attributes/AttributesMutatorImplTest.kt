package io.opentelemetry.kotlin.attributes

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertSame
import kotlin.test.assertTrue

internal class AttributesMutatorImplTest {

    private val attributeLimit = 8
    private val expected = mapOf(
        "string" to "value",
        "double" to 3.14,
        "boolean" to true,
        "long" to 90000000000000,
        "string_list" to listOf("string"),
        "double_list" to listOf(3.14),
        "boolean_list" to listOf(true),
        "long_list" to listOf(90000000000000)
    )

    @Test
    fun testAttributes() {
        val attrs = AttributesModel(attributeLimit).apply {
            addTestAttributes()
        }.attributes
        assertEquals(expected, attrs)
    }

    @Test
    fun testAttributesDoNotExceedLimit() {
        val attrs = AttributesModel(attributeLimit).apply {
            addTestAttributesAlternateValues()
            addTestAttributes("xyz")
            addTestAttributes()
        }.attributes
        assertEquals(expected, attrs)
    }

    @Test
    fun testStringValueTruncated() {
        val attrs = AttributesModel(attributeLimit = attributeLimit, attributeValueLengthLimit = 3).apply {
            setStringAttribute("key", "abcdef")
        }.attributes
        assertEquals("abc", attrs["key"])
    }

    @Test
    fun testStringValueAtLimit() {
        val attrs = AttributesModel(attributeLimit = attributeLimit, attributeValueLengthLimit = 5).apply {
            setStringAttribute("key", "hello")
        }.attributes
        assertEquals("hello", attrs["key"])
    }

    @Test
    fun testStringListValuesTruncated() {
        val attrs = AttributesModel(attributeLimit = attributeLimit, attributeValueLengthLimit = 2).apply {
            setStringListAttribute("key", listOf("hello", "world"))
        }.attributes
        @Suppress("UNCHECKED_CAST")
        assertEquals(listOf("he", "wo"), attrs["key"] as List<String>)
    }

    @Test
    fun testNonStringTypesUnaffected() {
        val attrs = AttributesModel(attributeLimit = attributeLimit, attributeValueLengthLimit = 1).apply {
            setLongAttribute("long", 123456789L)
            setDoubleAttribute("double", 3.14159)
            setBooleanAttribute("bool", true)
            setLongListAttribute("long_list", listOf(1L, 2L, 3L))
            setDoubleListAttribute("double_list", listOf(1.0, 2.0))
            setBooleanListAttribute("bool_list", listOf(true, false))
        }.attributes
        assertEquals(123456789L, attrs["long"])
        assertEquals(3.14159, attrs["double"])
        assertEquals(true, attrs["bool"])
        assertEquals(listOf(1L, 2L, 3L), attrs["long_list"])
        assertEquals(listOf(1.0, 2.0), attrs["double_list"])
        assertEquals(listOf(true, false), attrs["bool_list"])
    }

    @Test
    fun testKeyUpdateAtLimit() {
        val attrs = AttributesModel(attributeLimit = 1, attributeValueLengthLimit = 3).apply {
            setStringAttribute("key", "first")
            // update existing key. should still truncate even though at limit
            setStringAttribute("key", "abcdef")
        }.attributes
        assertEquals("abc", attrs["key"])
    }

    @Test
    fun testByteArrayAttribute() {
        val bytes = byteArrayOf(0x01, 0x02, 0x03)
        val attrs = AttributesModel(attributeLimit).apply {
            setByteArrayAttribute("bytes", bytes)
        }.attributes
        val stored = (attrs["bytes"] as AnyValue.BytesValue).value
        assertTrue(stored.contentEquals(bytes))
    }

    @Test
    fun testByteArrayAttributeIsCopied() {
        val bytes = byteArrayOf(0x01, 0x02, 0x03)
        val model = AttributesModel(attributeLimit).apply {
            setByteArrayAttribute("bytes", bytes)
        }
        bytes[0] = 0x09
        val stored = (model.attributes["bytes"] as AnyValue.BytesValue).value
        assertTrue(stored.contentEquals(byteArrayOf(0x01, 0x02, 0x03)))
    }

    @Test
    fun testByteArrayValueTruncated() {
        val attrs = AttributesModel(attributeLimit = attributeLimit, attributeValueLengthLimit = 3).apply {
            setByteArrayAttribute("bytes", byteArrayOf(0x01, 0x02, 0x03, 0x04, 0x05, 0x06))
        }.attributes
        val stored = (attrs["bytes"] as AnyValue.BytesValue).value
        assertTrue(stored.contentEquals(byteArrayOf(0x01, 0x02, 0x03)))
    }

    @Test
    fun testStringValueTruncatedWithEmoji() {
        // Emoji (😀) is a supplementary Unicode character requiring 2 UTF-16 code units
        // Truncating at 3 UTF-16 code units would split the surrogate pair, creating invalid UTF-8
        // With Unicode-safe truncation, the emoji is counted as 1 code point
        val attrs = AttributesModel(attributeLimit, attributeValueLengthLimit = 3).apply {
            setStringAttribute("key", "abc😀def")
        }.attributes
        assertEquals("abc", attrs["key"])
    }

    @Test
    fun testStringValueTruncatedBeforeSurrogatePair() {
        // Truncate right before an emoji, should not split the surrogate pair
        val attrs = AttributesModel(attributeLimit, attributeValueLengthLimit = 3).apply {
            setStringAttribute("key", "abc😀")
        }.attributes
        assertEquals("abc", attrs["key"])
    }

    @Test
    fun testStringValueTruncatedAfterSurrogatePair() {
        // Truncate after an emoji, should include the complete emoji
        val attrs = AttributesModel(attributeLimit, attributeValueLengthLimit = 4).apply {
            setStringAttribute("key", "abc😀def")
        }.attributes
        assertEquals("abc😀", attrs["key"])
    }

    @Test
    fun testStringListValueTruncatedWithEmoji() {
        val attrs = AttributesModel(attributeLimit, attributeValueLengthLimit = 4).apply {
            setStringListAttribute("key", listOf("abc😀def", "xyz"))
        }.attributes
        @Suppress("UNCHECKED_CAST")
        assertEquals(listOf("abc😀", "xyz"), attrs["key"] as List<String>)
    }

    @Test
    fun testMixedAsciiAndEmojiTruncated() {
        val attrs = AttributesModel(attributeLimit, attributeValueLengthLimit = 5).apply {
            setStringAttribute("key", "ab😀cd")
        }.attributes
        assertEquals("ab😀cd", attrs["key"])
    }

    @Test
    fun testShorterThanLimitUnchanged() {
        val attrs = AttributesModel(attributeLimit = attributeLimit, attributeValueLengthLimit = 10).apply {
            setStringAttribute("key", "ab😀cd")
        }.attributes
        assertEquals("ab😀cd", attrs["key"])
    }

    @Test
    fun testExactlyAtLimitUnchanged() {
        // "ab😀c" is 5 code points
        val attrs = AttributesModel(attributeLimit = attributeLimit, attributeValueLengthLimit = 5).apply {
            setStringAttribute("key", "ab😀c")
        }.attributes
        assertEquals("ab😀c", attrs["key"])
    }

    @Test
    fun testByteArrayValueAtLimit() {
        val bytes = byteArrayOf(0x01, 0x02, 0x03, 0x04, 0x05)
        val attrs = AttributesModel(attributeLimit, attributeValueLengthLimit = 5).apply {
            setByteArrayAttribute("bytes", bytes)
        }.attributes
        val stored = (attrs["bytes"] as AnyValue.BytesValue).value
        assertTrue(stored.contentEquals(bytes))
    }

    @Test
    fun testEmptyKeyIgnoredForAllTypes() {
        val attrs = AttributesModel(attributeLimit).apply {
            setBooleanAttribute("", true)
            setStringAttribute("", "value")
            setLongAttribute("", 1L)
            setDoubleAttribute("", 1.0)
            setBooleanListAttribute("", listOf(true))
            setStringListAttribute("", listOf("value"))
            setLongListAttribute("", listOf(1L))
            setDoubleListAttribute("", listOf(1.0))
            setByteArrayAttribute("", byteArrayOf(0x01))
            setAnyValueAttribute("", AnyValue.StringValue("value"))
        }.attributes
        assertEquals(emptyMap(), attrs)
    }

    @Test
    fun testAnyValueAttribute() {
        val nested = AnyValue.MapValue(
            mapOf(
                "s" to AnyValue.StringValue("hello"),
                "b" to AnyValue.BoolValue(true),
                "l" to AnyValue.LongValue(42L),
                "d" to AnyValue.DoubleValue(3.14),
                "n" to AnyValue.NullValue,
                "bytes" to AnyValue.BytesValue(byteArrayOf(0x01, 0x02)),
                "list" to AnyValue.ListValue(listOf(AnyValue.StringValue("x")))
            )
        )
        val attrs = AttributesModel(attributeLimit).apply {
            setAnyValueAttribute("any", nested)
        }.attributes
        assertEquals(nested, attrs["any"])
    }

    @Test
    fun testAnyValueEqualityAndHashCodeAcrossInstances() {
        val a = AttributesModel(attributeLimit).apply {
            setAnyValueAttribute("k", AnyValue.MapValue(mapOf("x" to AnyValue.StringValue("v"))))
        }
        val b = AttributesModel(attributeLimit).apply {
            setAnyValueAttribute("k", AnyValue.MapValue(mapOf("x" to AnyValue.StringValue("v"))))
        }
        assertEquals(a, b)
        assertEquals(a.hashCode(), b.hashCode())
    }

    @Test
    fun testAnyValueStringTruncatedRecursively() {
        val attrs = AttributesModel(
            attributeLimit,
            attributeValueLengthLimit = 3
        ).apply {
            setAnyValueAttribute(
                "map",
                AnyValue.MapValue(mapOf("k" to AnyValue.StringValue("abcdef")))
            )
            setAnyValueAttribute(
                "list",
                AnyValue.ListValue(listOf(AnyValue.StringValue("abcdef")))
            )
            setAnyValueAttribute("flat", AnyValue.StringValue("abcdef"))
        }.attributes

        val map = attrs["map"] as AnyValue.MapValue
        assertEquals("abc", (map.value["k"] as AnyValue.StringValue).value)
        val list = attrs["list"] as AnyValue.ListValue
        assertEquals("abc", (list.value[0] as AnyValue.StringValue).value)
        assertEquals("abc", (attrs["flat"] as AnyValue.StringValue).value)
    }

    @Test
    fun testAnyValueBytesTruncatedRecursively() {
        val attrs = AttributesModel(
            attributeLimit,
            attributeValueLengthLimit = 3
        ).apply {
            setAnyValueAttribute(
                "bytes",
                AnyValue.BytesValue(byteArrayOf(0x01, 0x02, 0x03, 0x04, 0x05))
            )
            setAnyValueAttribute(
                "nested",
                AnyValue.ListValue(
                    listOf(AnyValue.BytesValue(byteArrayOf(0x01, 0x02, 0x03, 0x04, 0x05)))
                )
            )
        }.attributes

        val flat = (attrs["bytes"] as AnyValue.BytesValue).value
        assertTrue(flat.contentEquals(byteArrayOf(0x01, 0x02, 0x03)))
        val nested = ((attrs["nested"] as AnyValue.ListValue).value[0] as AnyValue.BytesValue).value
        assertTrue(nested.contentEquals(byteArrayOf(0x01, 0x02, 0x03)))
    }

    @Test
    fun testAnyValueRespectsAttributeLimit() {
        val model = AttributesModel(1).apply {
            setAnyValueAttribute("first", AnyValue.StringValue("a"))
            setAnyValueAttribute("second", AnyValue.StringValue("b"))
        }
        val attrs = model.attributes
        assertEquals(1, attrs.size)
        assertEquals(AnyValue.StringValue("a"), attrs["first"])
    }

    @Test
    fun testEqualityReflexive() {
        val attrs = AttributesModel(attributeLimit).apply { addTestAttributes() }
        assertEquals(attrs, attrs)
    }

    @Test
    fun testEqualityWithSameContent() {
        val a = AttributesModel(attributeLimit).apply { addTestAttributes() }
        val b = AttributesModel(attributeLimit).apply { addTestAttributes() }
        assertEquals(a, b)
    }

    @Test
    fun testEqualityEmptyInstances() {
        assertEquals(AttributesModel(), AttributesModel())
    }

    @Test
    fun testInequalityWithDifferentContent() {
        val a = AttributesModel(attributeLimit).apply { setStringAttribute("key", "a") }
        val b = AttributesModel(attributeLimit).apply { setStringAttribute("key", "b") }
        assertNotEquals(a, b)
    }

    @Test
    fun testInequalityWithDifferentKeys() {
        val a = AttributesModel(attributeLimit).apply { setStringAttribute("key1", "value") }
        val b = AttributesModel(attributeLimit).apply { setStringAttribute("key2", "value") }
        assertNotEquals(a, b)
    }

    @Test
    fun testHashCodeConsistency() {
        val a = AttributesModel(attributeLimit).apply { addTestAttributes() }
        val b = AttributesModel(attributeLimit).apply { addTestAttributes() }
        assertEquals(a.hashCode(), b.hashCode())
    }

    @Test
    fun testEqualityWithMatchingByteArrayContent() {
        val a = AttributesModel(attributeLimit).apply {
            setByteArrayAttribute("bytes", byteArrayOf(0x01, 0x02, 0x03))
        }
        val b = AttributesModel(attributeLimit).apply {
            setByteArrayAttribute("bytes", byteArrayOf(0x01, 0x02, 0x03))
        }
        assertEquals(a, b)
        assertEquals(a.hashCode(), b.hashCode())
    }

    @Test
    fun testInequalityWithDifferingByteArrayContent() {
        val a = AttributesModel(attributeLimit).apply {
            setByteArrayAttribute("bytes", byteArrayOf(0x01, 0x02, 0x03))
        }
        val b = AttributesModel(attributeLimit).apply {
            setByteArrayAttribute("bytes", byteArrayOf(0x01, 0x02, 0x04))
        }
        assertNotEquals(a, b)
    }

    @Test
    fun testBooleanLongDoubleListsAreCopied() {
        val bools = mutableListOf(true)
        val longs = mutableListOf(1L)
        val doubles = mutableListOf(1.0)
        val attrs = AttributesModel(attributeLimit).apply {
            setBooleanListAttribute("bools", bools)
            setLongListAttribute("longs", longs)
            setDoubleListAttribute("doubles", doubles)
        }.attributes
        bools.add(false)
        longs.add(2L)
        doubles.add(2.0)
        assertEquals(listOf(true), attrs["bools"])
        assertEquals(listOf(1L), attrs["longs"])
        assertEquals(listOf(1.0), attrs["doubles"])
    }

    @Test
    fun testAnyValueListAndBytesAreCopied() {
        val items = mutableListOf<AnyValue>(AnyValue.StringValue("a"))
        val bytes = byteArrayOf(1, 2)
        val nestedItems = mutableListOf<AnyValue>(AnyValue.LongValue(1L))
        val nested = mutableMapOf<String, AnyValue>("list" to AnyValue.ListValue(nestedItems))
        val attrs = AttributesModel(attributeLimit).apply {
            setAnyValueAttribute("list", AnyValue.ListValue(items))
            setAnyValueAttribute("bytes", AnyValue.BytesValue(bytes))
            setAnyValueAttribute("map", AnyValue.MapValue(nested))
        }.attributes
        items.add(AnyValue.StringValue("b"))
        bytes[0] = 9
        nestedItems.add(AnyValue.LongValue(2L))
        nested["extra"] = AnyValue.StringValue("x")

        val storedList = (attrs["list"] as AnyValue.ListValue).value
        assertEquals(listOf(AnyValue.StringValue("a")), storedList)
        assertTrue((attrs["bytes"] as AnyValue.BytesValue).value.contentEquals(byteArrayOf(1, 2)))
        val storedMap = attrs["map"] as AnyValue.MapValue
        assertEquals(
            listOf(AnyValue.LongValue(1L)),
            (storedMap.value["list"] as AnyValue.ListValue).value,
        )
        assertEquals(null, storedMap.value["extra"])
    }

    @Test
    fun testAnyValueCyclicListIsReplacedWithNull() {
        val items = mutableListOf<AnyValue>(AnyValue.StringValue("a"))
        val list = AnyValue.ListValue(items)
        items.add(list)
        val attrs = AttributesModel(attributeLimit).apply {
            setAnyValueAttribute("list", list)
        }.attributes
        assertEquals(
            AnyValue.ListValue(listOf(AnyValue.StringValue("a"), AnyValue.NullValue)),
            attrs["list"],
        )
    }

    @Test
    fun testAnyValueCyclicMapIsReplacedWithNull() {
        val entries = mutableMapOf<String, AnyValue>()
        val map = AnyValue.MapValue(entries)
        entries["self"] = map
        val attrs = AttributesModel(attributeLimit).apply {
            setAnyValueAttribute("map", map)
        }.attributes
        assertEquals(
            AnyValue.MapValue(mapOf("self" to AnyValue.NullValue)),
            attrs["map"],
        )
    }

    @Test
    fun testAnyValueDeepNestingIsBounded() {
        var value: AnyValue = AnyValue.StringValue("leaf")
        repeat(100) { value = AnyValue.ListValue(listOf(value)) }
        var observed = storedAnyValue("deep", value)
        var depth = 0
        while (observed is AnyValue.ListValue) {
            observed = observed.value.single()
            depth++
        }
        assertEquals(64, depth)
        assertSame(AnyValue.NullValue, observed)
    }

    @Test
    fun testAnyValueAtDepthLimitIsPreserved() {
        var value: AnyValue = AnyValue.StringValue("leaf")
        repeat(15) { value = AnyValue.ListValue(listOf(value)) }
        var observed = storedAnyValue("deep", value)
        var depth = 0
        while (observed is AnyValue.ListValue) {
            observed = observed.value.single()
            depth++
        }
        assertEquals(15, depth)
        assertEquals(AnyValue.StringValue("leaf"), observed)
    }

    @Test
    fun testAnyValueLeafBeyondDepthBecomesNull() {
        var value: AnyValue = AnyValue.StringValue("leaf")
        repeat(65) { value = AnyValue.ListValue(listOf(value)) }
        var observed = storedAnyValue("deep", value)
        var depth = 0
        while (observed is AnyValue.ListValue) {
            observed = observed.value.single()
            depth++
        }
        assertEquals(64, depth)
        assertSame(AnyValue.NullValue, observed)
    }

    @Test
    fun testAnyValueCyclicValueIsTruncatedAndBounded() {
        val items = mutableListOf<AnyValue>(AnyValue.StringValue("abcdef"))
        val list = AnyValue.ListValue(items)
        items.add(list)
        val attrs = AttributesModel(
            attributeLimit = attributeLimit,
            attributeValueLengthLimit = 3,
        ).apply {
            setAnyValueAttribute("list", list)
        }.attributes
        assertEquals(
            AnyValue.ListValue(listOf(AnyValue.StringValue("abc"), AnyValue.NullValue)),
            attrs["list"],
        )
    }

    @Test
    fun testNegativeLimitsFallBackToDefaults() {
        val attrs = AttributesModel(-1, attributeValueLengthLimit = -1, attributeValueDepthLimit = -1).apply {
            setStringAttribute("key", "abcdef")
            setByteArrayAttribute("bytes", byteArrayOf(1, 2, 3))
            setAnyValueAttribute("nested", nestedList(depth = 20))
        }
        assertEquals("abcdef", attrs.attributes["key"])
        assertEquals(nestedList(depth = 20), attrs.attributes["nested"])
        assertEquals(0, attrs.droppedAttributesCount)
    }

    @Test
    fun testAttributeValueDepthLimitReplacesOnlyDeeperContainers() {
        val nested = AnyValue.MapValue(
            mapOf(
                "scalar" to AnyValue.StringValue("ok"),
                "child" to AnyValue.ListValue(listOf(AnyValue.LongValue(1))),
            )
        )
        val limited = AttributesModel(attributeLimit = attributeLimit, attributeValueDepthLimit = 1).apply {
            setAnyValueAttribute("map", nested)
        }.attributes
        assertEquals(
            AnyValue.MapValue(
                mapOf(
                    "scalar" to AnyValue.StringValue("ok"),
                    "child" to AnyValue.NullValue,
                )
            ),
            limited["map"],
        )

        val zeroLimited = AttributesModel(attributeLimit = attributeLimit, attributeValueDepthLimit = 0).apply {
            setAnyValueAttribute("map", nested)
            setAnyValueAttribute("scalar", AnyValue.StringValue("keep"))
        }.attributes
        assertEquals(AnyValue.NullValue, zeroLimited["map"])
        assertEquals(AnyValue.StringValue("keep"), zeroLimited["scalar"])
    }

    @Test
    fun testZeroDepthLimitTruncatesTypedListSetters() {
        val zeroLimited = AttributesModel(attributeLimit = attributeLimit, attributeValueDepthLimit = 0).apply {
            setBooleanListAttribute("bools", listOf(true, false))
            setStringListAttribute("strings", listOf("a", "b"))
            setLongListAttribute("longs", listOf(1L, 2L))
            setDoubleListAttribute("doubles", listOf(1.5, 2.5))
            setStringListAttribute("emptyStrings", emptyList())
            setStringAttribute("scalar", "keep")
        }.attributes
        assertEquals(AnyValue.NullValue, zeroLimited["bools"])
        assertEquals(AnyValue.NullValue, zeroLimited["strings"])
        assertEquals(AnyValue.NullValue, zeroLimited["longs"])
        assertEquals(AnyValue.NullValue, zeroLimited["doubles"])
        assertEquals(AnyValue.NullValue, zeroLimited["emptyStrings"])
        assertEquals("keep", zeroLimited["scalar"])

        val depthOne = AttributesModel(attributeLimit = attributeLimit, attributeValueDepthLimit = 1).apply {
            setBooleanListAttribute("bools", listOf(true))
            setStringListAttribute("strings", listOf("a"))
            setLongListAttribute("longs", listOf(1L))
            setDoubleListAttribute("doubles", listOf(1.5))
        }.attributes
        assertEquals(listOf(true), depthOne["bools"])
        assertEquals(listOf("a"), depthOne["strings"])
        assertEquals(listOf(1L), depthOne["longs"])
        assertEquals(listOf(1.5), depthOne["doubles"])
    }

    private fun nestedList(depth: Int): AnyValue {
        var value: AnyValue = AnyValue.StringValue("leaf")
        repeat(depth) { value = AnyValue.ListValue(listOf(value)) }
        return value
    }

    private fun storedAnyValue(key: String, value: AnyValue): Any? =
        AttributesModel(attributeLimit).apply {
            setAnyValueAttribute(key, value)
        }.attributes[key]

    private fun AttributesMutator.addTestAttributes(keyToken: String = "") {
        setStringAttribute("string$keyToken", "value")
        setDoubleAttribute("double$keyToken", 3.14)
        setBooleanAttribute("boolean$keyToken", true)
        setLongAttribute("long$keyToken", 90000000000000)
        setStringListAttribute("string_list$keyToken", listOf("string"))
        setDoubleListAttribute("double_list$keyToken", listOf(3.14))
        setBooleanListAttribute("boolean_list$keyToken", listOf(true))
        setLongListAttribute("long_list$keyToken", listOf(90000000000000))
    }

    private fun AttributesMutator.addTestAttributesAlternateValues() {
        setStringAttribute("string", "override")
        setDoubleAttribute("double", 5.4)
        setBooleanAttribute("boolean", false)
        setLongAttribute("long", 80000000000000)
        setStringListAttribute("string_list", listOf("override"))
        setDoubleListAttribute("double_list", listOf(5.4))
        setBooleanListAttribute("boolean_list", listOf(false))
        setLongListAttribute("long_list", listOf(80000000000000))
    }
}
