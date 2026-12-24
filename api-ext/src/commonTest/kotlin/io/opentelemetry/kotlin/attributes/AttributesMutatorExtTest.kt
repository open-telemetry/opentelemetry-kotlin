package io.opentelemetry.kotlin.attributes

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

internal class AttributesMutatorExtTest {

    @Test
    fun `can set attributes with map`() {
        val mutator = FakeAttributesMutator()
        mutator.setLongAttribute("existing", 55.44.toLong())
        val anyValue = AnyValue.MapValue(mapOf("nested" to AnyValue.StringValue("v")))
        val map = mapOf(
            Pair("foo", "bar"), Pair("long", 21L),
            Pair("double", 21.5), Pair("float", 22.5f), Pair("bool", true),
            Pair("bytearray", byteArrayOf(1, 2, 3)),
            Pair("list", listOf("foo", "bar", "baz")),
            Pair("tostring", TestObj("flim", 66L)),
            Pair("arrayobj", arrayOf(TestObj("one", 1), TestObj("two", 2))),
            Pair("anyvalue", anyValue)
        )
        mutator.setAttributes(map)

        assertEquals("bar", mutator.attributes["foo"])
        assertEquals(21L, mutator.attributes["long"])
        assertEquals(21.5, mutator.attributes["double"])
        assertEquals(22.5, mutator.attributes["float"])
        assertTrue(byteArrayOf(1, 2, 3).contentEquals(mutator.attributes["bytearray"] as ByteArray?))
        assertEquals(listOf("foo", "bar", "baz"), mutator.attributes["list"])
        assertEquals("TestObj(first=flim, second=66)", mutator.attributes["tostring"])
        assertEquals(
            AnyValue.ListValue(
                listOf(
                    AnyValue.StringValue("TestObj(first=one, second=1)"),
                    AnyValue.StringValue("TestObj(first=two, second=2)")
                )
            ),
            mutator.attributes["arrayobj"]
        )
        assertEquals(55.44.toLong(), mutator.attributes["existing"])
        assertEquals(anyValue, mutator.attributes["anyvalue"])
    }

    @Test
    fun `can set attributes from collections of every supported type`() {
        val mutator = FakeAttributesMutator()
        mutator.setAttributes(
            mapOf(
                "string" to "value",
                "long" to 5L,
                "double" to 10.5,
                "bool" to true,
                "stringList" to listOf("value"),
                "longList" to mutableListOf(5L),
                "doubleList" to setOf(10.5),
                "boolList" to arrayOf(true),
                "complex" to ComplexObject(),
            )
        )
        val observed = mutator.attributes
        assertEquals("value", observed["string"])
        assertEquals(5L, observed["long"])
        assertEquals(10.5, observed["double"])
        assertEquals(true, observed["bool"])
        assertEquals(listOf("value"), observed["stringList"])
        assertEquals(listOf(5L), observed["longList"])
        assertEquals(listOf(10.5), observed["doubleList"])
        assertEquals(listOf(true), observed["boolList"])
        assertEquals("ComplexObject", observed["complex"])
    }

    @Test
    fun testAnyValueAttributeStorage() {
        val mutator = FakeAttributesMutator()
        val anyValue = AnyValue.MapValue(mapOf("nested" to AnyValue.StringValue("v")))
        mutator.setAttributes(mapOf("any" to anyValue))
        assertEquals(anyValue, mutator.attributes["any"])
    }

    @Test
    fun `whole doubles and floats stay doubles`() {
        val mutator = FakeAttributesMutator()
        mutator.setAttributes(
            mapOf(
                "double" to 42.0,
                "float" to 42.0f,
                "doubleList" to listOf(1.0, 2.0),
                "floatList" to listOf(1.0f, 2.0f),
                "longAndDouble" to listOf(1L, 2.0),
                "nested" to mapOf("f" to 3.0f),
            )
        )
        val observed = mutator.attributes
        assertEquals(42.0, observed["double"])
        assertEquals(42.0, observed["float"])
        assertEquals(listOf(1.0, 2.0), observed["doubleList"])
        assertEquals(listOf(1.0, 2.0), observed["floatList"])
        assertEquals(listOf(1.0, 2.0), observed["longAndDouble"])
        assertEquals(AnyValue.MapValue(mapOf("f" to AnyValue.DoubleValue(3.0))), observed["nested"])
    }

    @Test
    fun `floats keep their decimal representation`() {
        val mutator = FakeAttributesMutator()
        mutator.setAttributes(
            mapOf(
                "float" to 1.1f,
                "floatList" to listOf(1.1f, 2.5f),
                "nested" to mapOf("f" to 1.1f),
                "nan" to Float.NaN,
                "infinity" to Float.NEGATIVE_INFINITY,
            )
        )
        val observed = mutator.attributes
        assertEquals(1.1, observed["float"])
        assertEquals(listOf(1.1, 2.5), observed["floatList"])
        assertEquals(AnyValue.MapValue(mapOf("f" to AnyValue.DoubleValue(1.1))), observed["nested"])
        assertEquals(Double.NaN, observed["nan"])
        assertEquals(Double.NEGATIVE_INFINITY, observed["infinity"])
    }

    @Test
    fun `can set a single attribute`() {
        val mutator = FakeAttributesMutator()
        mutator.setAttribute("string", "value")
        mutator.setAttribute("double", 42.0)
        mutator.setAttribute("list", listOf(1L, 2L))
        assertEquals(
            mapOf("string" to "value", "double" to 42.0, "list" to listOf(1L, 2L)),
            mutator.attributes
        )
    }

    @Test
    fun `a throwing value does not prevent later attributes from being set`() {
        val mutator = FakeAttributesMutator()
        val exc = assertFailsWith<IllegalStateException> {
            mutator.setAttributes(
                mapOf(
                    "before" to "a",
                    "first" to ThrowingObject("first"),
                    "between" to "b",
                    "second" to ThrowingObject("second"),
                    "after" to "c",
                )
            )
        }
        assertEquals("first", exc.message)
        assertEquals(mapOf<String, Any>("before" to "a", "between" to "b", "after" to "c"), mutator.attributes)
    }

    @Test
    fun `byte arrays are set rather than dropped`() {
        val mutator = FakeAttributesMutator()
        mutator.setAttributes(mapOf("bytes" to byteArrayOf(1, 2)))
        assertTrue(byteArrayOf(1, 2).contentEquals(mutator.attributes["bytes"] as ByteArray?))
    }

    @Test
    fun `empty collections are set rather than dropped`() {
        val mutator = FakeAttributesMutator()
        mutator.setAttributes(
            mapOf(
                "emptyList" to emptyList<String>(),
                "emptySet" to emptySet<Long>(),
                "emptyArray" to emptyArray<Any>(),
            )
        )
        val observed = mutator.attributes
        assertEquals(emptyList<String>(), observed["emptyList"])
        assertEquals(emptyList<String>(), observed["emptySet"])
        assertEquals(emptyList<String>(), observed["emptyArray"])
    }

    @Test
    fun `collections containing nulls become AnyValue ListValue with NullValue`() {
        val mutator = FakeAttributesMutator()
        mutator.setAttributes(
            mapOf(
                "stringsAndNull" to listOf("a", null),
                "longsAndNull" to listOf(1L, null),
                "onlyNulls" to listOf(null, null),
                "arrayWithNull" to arrayOf("a", null),
            )
        )
        val observed = mutator.attributes
        assertEquals(
            AnyValue.ListValue(listOf(AnyValue.StringValue("a"), AnyValue.NullValue)),
            observed["stringsAndNull"]
        )
        assertEquals(
            AnyValue.ListValue(listOf(AnyValue.LongValue(1L), AnyValue.NullValue)),
            observed["longsAndNull"]
        )
        assertEquals(
            AnyValue.ListValue(listOf(AnyValue.NullValue, AnyValue.NullValue)),
            observed["onlyNulls"]
        )
        assertEquals(
            AnyValue.ListValue(listOf(AnyValue.StringValue("a"), AnyValue.NullValue)),
            observed["arrayWithNull"]
        )
    }

    @Test
    fun `heterogeneous collections become AnyValue ListValue`() {
        val mutator = FakeAttributesMutator()
        mutator.setAttributes(mapOf("mixed" to listOf("a", 1L, true)))
        assertEquals(
            AnyValue.ListValue(listOf(AnyValue.StringValue("a"), AnyValue.LongValue(1L), AnyValue.BoolValue(true))),
            mutator.attributes["mixed"]
        )
    }

    @Test
    fun `primitive arrays become matching typed list`() {
        val mutator = FakeAttributesMutator()
        mutator.setAttributes(
            mapOf(
                "booleans" to booleanArrayOf(true, false),
                "longs" to longArrayOf(10L, 20L),
                "ints" to intArrayOf(1, 2),
                "shorts" to shortArrayOf(3.toShort(), 4.toShort()),
                "doubles" to doubleArrayOf(1.5, 2.5),
                "floats" to floatArrayOf(3.5f, 4.5f),
                "chars" to charArrayOf('x', 'y'),
            )
        )
        val observed = mutator.attributes
        assertEquals(listOf(true, false), observed["booleans"])
        assertEquals(listOf(10L, 20L), observed["longs"])
        assertEquals(listOf(1L, 2L), observed["ints"])
        assertEquals(listOf(3L, 4L), observed["shorts"])
        assertEquals(listOf(1.5, 2.5), observed["doubles"])
        assertEquals(listOf(3.5, 4.5), observed["floats"])
        assertEquals(listOf("x", "y"), observed["chars"])
    }

    @Test
    fun `maps become AnyValue MapValue with keys converted via toString`() {
        val mutator = FakeAttributesMutator()
        mutator.setAttributes(
            mapOf(
                "simpleMap" to mapOf("k" to "v", "num" to 42L),
                "nonStringKeyMap" to mapOf(123 to "val", true to false),
                "nestedMap" to mapOf("inner" to mapOf("a" to 1L)),
                "mapWithNull" to mapOf("nullKey" to null),
            )
        )
        val observed = mutator.attributes
        assertEquals(
            AnyValue.MapValue(mapOf("k" to AnyValue.StringValue("v"), "num" to AnyValue.LongValue(42L))),
            observed["simpleMap"]
        )
        assertEquals(
            AnyValue.MapValue(mapOf("123" to AnyValue.StringValue("val"), "true" to AnyValue.BoolValue(false))),
            observed["nonStringKeyMap"]
        )
        assertEquals(
            AnyValue.MapValue(mapOf("inner" to AnyValue.MapValue(mapOf("a" to AnyValue.LongValue(1L))))),
            observed["nestedMap"]
        )
        assertEquals(
            AnyValue.MapValue(mapOf("nullKey" to AnyValue.NullValue)),
            observed["mapWithNull"]
        )
    }

    @Test
    fun `map-key collisions keep the last entry`() {
        val mutator = FakeAttributesMutator()
        mutator.setAttributes(
            mapOf(
                "collidingMap" to mapOf(1 to "numeric", "1" to "text"),
            )
        )
        val observed = mutator.attributes["collidingMap"]
        assertEquals(
            AnyValue.MapValue(mapOf("1" to AnyValue.StringValue("text"))),
            observed
        )
    }

    @Test
    fun `map-key collisions keep the last entry for multiple colliding keys`() {
        val mutator = FakeAttributesMutator()
        val map = linkedMapOf<Any, String>(
            CollidingKey(1) to "first",
            CollidingKey(2) to "second",
            CollidingKey(3) to "third",
        )
        mutator.setAttributes(mapOf("colliding" to map))
        val observed = mutator.attributes["colliding"]
        assertEquals(
            AnyValue.MapValue(mapOf("same" to AnyValue.StringValue("third"))),
            observed
        )
    }

    @Test
    fun `recursive conversion preserves DoubleValue for whole-valued Double and negative zero`() {
        val mutator = FakeAttributesMutator()
        mutator.setAttributes(
            mapOf(
                "nested" to mapOf("whole" to 1.0, "negZero" to -0.0),
                "nestedList" to listOf(mapOf("d" to 2.0)),
            )
        )
        val observed = mutator.attributes
        assertEquals(
            AnyValue.MapValue(
                mapOf(
                    "whole" to AnyValue.DoubleValue(1.0),
                    "negZero" to AnyValue.DoubleValue(-0.0),
                )
            ),
            observed["nested"]
        )
        assertEquals(
            AnyValue.ListValue(
                listOf(
                    AnyValue.MapValue(mapOf("d" to AnyValue.DoubleValue(2.0)))
                )
            ),
            observed["nestedList"]
        )
    }

    @Test
    fun `nested maps depth boundary preserves leaf up to maximum depth`() {
        val mutator = FakeAttributesMutator()
        var current: Any = "leaf"
        repeat(15) {
            current = mapOf("next" to current)
        }
        mutator.setAttributes(mapOf("chain15" to current))

        var node = mutator.attributes["chain15"] as AnyValue
        repeat(15) {
            val mapValue = node as AnyValue.MapValue
            node = checkNotNull(mapValue.value["next"])
        }
        assertEquals(AnyValue.StringValue("leaf"), node)

        var deeper: Any = "leaf"
        repeat(16) {
            deeper = mapOf("next" to deeper)
        }
        mutator.setAttributes(mapOf("chain16" to deeper))
        var deepNode = mutator.attributes["chain16"] as AnyValue
        repeat(16) {
            val mapValue = deepNode as AnyValue.MapValue
            deepNode = checkNotNull(mapValue.value["next"])
        }
        assertEquals(AnyValue.NullValue, deepNode)
    }

    @Test
    fun `byteArray elements inside lists become BytesValue`() {
        val mutator = FakeAttributesMutator()
        val bytes1 = byteArrayOf(1, 2)
        val bytes2 = byteArrayOf(3, 4)
        mutator.setAttributes(
            mapOf(
                "byteArrayList" to listOf(bytes1, bytes2),
                "mixedWithBytes" to listOf("text", bytes1, null),
            )
        )
        val observed = mutator.attributes
        assertEquals(
            AnyValue.ListValue(listOf(AnyValue.BytesValue(bytes1), AnyValue.BytesValue(bytes2))),
            observed["byteArrayList"]
        )
        assertEquals(
            AnyValue.ListValue(listOf(AnyValue.StringValue("text"), AnyValue.BytesValue(bytes1), AnyValue.NullValue)),
            observed["mixedWithBytes"]
        )
    }

    @Test
    fun `self-referential root list replaces self-reference with NullValue without extra nesting`() {
        val mutator = FakeAttributesMutator()
        val list = ArrayList<Any?>()
        list.add(list)
        mutator.setAttributes(mapOf("selfList" to list))
        assertEquals(
            AnyValue.ListValue(listOf(AnyValue.NullValue)),
            mutator.attributes["selfList"]
        )
    }

    @Test
    fun `self-referential root array replaces self-reference with NullValue without extra nesting`() {
        val mutator = FakeAttributesMutator()
        val arr = arrayOfNulls<Any>(1)
        arr[0] = arr
        mutator.setAttributes(mapOf("selfArray" to arr))
        assertEquals(
            AnyValue.ListValue(listOf(AnyValue.NullValue)),
            mutator.attributes["selfArray"]
        )
    }

    @Test
    fun `self-referential root list with other elements and nulls preserves elements and avoids extra nesting`() {
        val mutator = FakeAttributesMutator()
        val list = ArrayList<Any?>()
        list.add("start")
        list.add(null)
        list.add(list)
        mutator.setAttributes(mapOf("mixedSelfList" to list))
        assertEquals(
            AnyValue.ListValue(listOf(AnyValue.StringValue("start"), AnyValue.NullValue, AnyValue.NullValue)),
            mutator.attributes["mixedSelfList"]
        )
    }

    @Test
    fun `unsigned integers within Long range are recorded as longs and larger ULong as decimal strings`() {
        val mutator = FakeAttributesMutator()
        val maxSigned = Long.MAX_VALUE.toULong()
        val overflow = maxSigned + 1uL

        mutator.setAttribute("uByte", 5u.toUByte())
        mutator.setAttribute("uShort", 12u.toUShort())
        mutator.setAttribute("uInt", 5u)
        mutator.setAttribute("uLongFits", maxSigned)
        mutator.setAttribute("uLongOverflow", overflow)
        mutator.setAttributes(
            mapOf(
                "uIntList" to listOf(1u, 2u),
                "uLongMixedList" to listOf(1uL, overflow),
                "uMap" to mapOf(1u to 2u, "big" to ULong.MAX_VALUE),
            )
        )

        val observed = mutator.attributes
        assertEquals(5L, observed["uByte"])
        assertEquals(12L, observed["uShort"])
        assertEquals(5L, observed["uInt"])
        assertEquals(Long.MAX_VALUE, observed["uLongFits"])
        assertEquals(overflow.toString(), observed["uLongOverflow"])
        assertEquals(listOf(1L, 2L), observed["uIntList"])
        assertEquals(
            AnyValue.ListValue(listOf(AnyValue.LongValue(1L), AnyValue.StringValue(overflow.toString()))),
            observed["uLongMixedList"]
        )
        assertEquals(
            AnyValue.MapValue(
                mapOf(
                    "1" to AnyValue.LongValue(2L),
                    "big" to AnyValue.StringValue(ULong.MAX_VALUE.toString()),
                )
            ),
            observed["uMap"]
        )
    }

    private data class TestObj(val first: String, val second: Long)

    private class CollidingKey(val id: Int) {
        override fun toString(): String = "same"
    }

    private class ThrowingObject(private val message: String) {
        override fun toString(): String = error(message)
    }

    private class ComplexObject {
        override fun toString(): String = "ComplexObject"
    }
}
