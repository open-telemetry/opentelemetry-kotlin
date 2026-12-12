package io.opentelemetry.kotlin

import io.opentelemetry.kotlin.attributes.AnyValue
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals

internal class InstrumentationScopeInfoImplTest {

    @Test
    fun equalNestedAnyValueAttributesHaveMatchingHashCodes() {
        val first = InstrumentationScopeInfoImpl(
            name = "scope",
            version = "1.0",
            schemaUrl = null,
            attributes = mapOf(
                "nested" to AnyValue.MapValue(
                    linkedMapOf(
                        "a" to AnyValue.ListValue(
                            listOf(
                                AnyValue.StringValue("x"),
                                AnyValue.BytesValue(byteArrayOf(1, 2, 3)),
                                AnyValue.ListValue(emptyList()),
                                AnyValue.MapValue(emptyMap()),
                            )
                        ),
                        "b" to AnyValue.NullValue,
                    )
                ),
            ),
        )
        val reordered = InstrumentationScopeInfoImpl(
            name = "scope",
            version = "1.0",
            schemaUrl = null,
            attributes = mapOf(
                "nested" to AnyValue.MapValue(
                    linkedMapOf(
                        "b" to AnyValue.NullValue,
                        "a" to AnyValue.ListValue(
                            listOf(
                                AnyValue.StringValue("x"),
                                AnyValue.BytesValue(byteArrayOf(1, 2, 3)),
                                AnyValue.ListValue(emptyList()),
                                AnyValue.MapValue(emptyMap()),
                            )
                        ),
                    )
                ),
            ),
        )

        assertEquals(first, reordered)
        assertEquals(first.hashCode(), reordered.hashCode())
    }

    @Test
    fun wideListsWithAnEarlyDifferenceAreNotEqual() {
        val leaf = AnyValue.StringValue("x")
        val size = 100_000
        fun scope(values: List<AnyValue>): InstrumentationScopeInfoImpl = InstrumentationScopeInfoImpl(
            name = "scope",
            version = null,
            schemaUrl = null,
            attributes = mapOf("wide" to AnyValue.ListValue(values)),
        )
        val first = scope(List(size) { leaf })
        val differingAtFirstElement = scope(List(size) { if (it == 0) { AnyValue.StringValue("y") } else { leaf } })
        val equal = scope(List(size) { leaf })

        assertNotEquals(first, differingAtFirstElement)
        assertEquals(first, equal)
        assertEquals(first.hashCode(), equal.hashCode())
    }

    @Test
    fun wideMapsWithAMissingKeyAreNotEqual() {
        val size = 50_000
        fun values(missingIndex: Int?): Map<String, AnyValue> = buildMap {
            for (i in 0 until size) {
                if (i != missingIndex) {
                    put(i.toString(), AnyValue.LongValue(i.toLong()))
                }
            }
        }
        fun scope(map: Map<String, AnyValue>): InstrumentationScopeInfoImpl = InstrumentationScopeInfoImpl(
            name = "scope",
            version = null,
            schemaUrl = null,
            attributes = mapOf("wide" to AnyValue.MapValue(map)),
        )
        val first = scope(values(null))
        val missingFirstKey = scope(values(0))
        val missingLastKey = scope(values(size - 1))

        assertNotEquals(first, missingFirstKey)
        assertNotEquals(first, missingLastKey)
    }

    @Test
    fun differingNestedAnyValueAttributesAreNotEqual() {
        val base = InstrumentationScopeInfoImpl(
            name = "scope",
            version = null,
            schemaUrl = null,
            attributes = mapOf(
                "v" to AnyValue.ListValue(listOf(AnyValue.MapValue(mapOf("k" to AnyValue.LongValue(1L))))),
            ),
        )
        val diffLeaf = InstrumentationScopeInfoImpl(
            name = "scope",
            version = null,
            schemaUrl = null,
            attributes = mapOf(
                "v" to AnyValue.ListValue(listOf(AnyValue.MapValue(mapOf("k" to AnyValue.LongValue(2L))))),
            ),
        )
        val diffType = InstrumentationScopeInfoImpl(
            name = "scope",
            version = null,
            schemaUrl = null,
            attributes = mapOf(
                "v" to AnyValue.MapValue(mapOf("k" to AnyValue.LongValue(1L))),
            ),
        )
        val diffNonAnyValue = InstrumentationScopeInfoImpl(
            name = "scope",
            version = null,
            schemaUrl = null,
            attributes = mapOf("v" to "plain"),
        )

        assertNotEquals(base, diffLeaf)
        assertNotEquals(base, diffType)
        assertNotEquals(base, diffNonAnyValue)
    }
}
