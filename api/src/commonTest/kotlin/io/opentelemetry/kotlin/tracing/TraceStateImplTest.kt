package io.opentelemetry.kotlin.tracing

import io.opentelemetry.kotlin.propagation.TraceStateMarshaller
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

internal class TraceStateImplTest {

    @Test
    fun testEmptyTraceStateReturnsNullForKey() {
        val traceState = TraceStateImpl.EMPTY

        assertNull(traceState.get("any-key"))
        assertTrue(traceState.asMap().isEmpty())
    }

    @Test
    fun testTraceStateRetrievesValues() {
        val traceState = TraceStateImpl.EMPTY
            .put("key", "value")
            .put("version", "1.0")

        assertEquals("value", traceState.get("key"))
        assertEquals("1.0", traceState.get("version"))
        assertNull(traceState.get("missing-key"))
    }

    @Test
    fun testAsMapPerformsDeepCopy() {
        val traceState = TraceStateImpl.EMPTY
            .put("key1", "value1")
            .put("key2", "value2")

        val mapFromTraceState = traceState.asMap()
        assertEquals(2, mapFromTraceState.size)
        assertEquals("value1", mapFromTraceState["key1"])
        assertEquals("value2", mapFromTraceState["key2"])

        // Verify it's a copy by adding a pair to the original
        traceState.put("key3", "value3")

        // Original map should be unchanged
        assertEquals(2, mapFromTraceState.size)
        assertNull(mapFromTraceState["key3"])
    }

    @Test
    fun testEmptyValues() {
        val original = TraceStateImpl.EMPTY
        val traceState = original
            .put("empty", "")
            .put("space", " ")
        assertSame(original, traceState)
    }

    @Test
    fun testWhitespaceIgnored() {
        val traceState = TraceStateImpl.EMPTY

        // Invalid values with control characters should return same instance
        val result1 = traceState.put("key", "value\twith\ttab")
        assertSame(traceState, result1)

        val result2 = traceState.put("key", "value\nwith\nnewline")
        assertSame(traceState, result2)

        val result3 = traceState.put("key", "value\rwith\rcarriage")
        assertSame(traceState, result3)

        val result4 = traceState.put("key", "value\r\nwith\r\ncrlf")
        assertSame(traceState, result4)
    }

    @Test
    fun testPutAddingNewKvp() {
        val traceState = TraceStateImpl.EMPTY
        val newTraceState = traceState.put("key", "value")

        assertNull(traceState.get("key")) // Original unchanged
        assertEquals("value", newTraceState.get("key"))
    }

    @Test
    fun testPutUpdatesExistingKvp() {
        val original = TraceStateImpl.EMPTY.put("vendor", "old-value")
        val updated = original.put("vendor", "new-value")

        assertEquals("old-value", original.get("vendor")) // Original unchanged
        assertEquals("new-value", updated.get("vendor"))
    }

    @Test
    fun testRemovingKeyReturnsNewInstance() {
        val original = TraceStateImpl.EMPTY
            .put("key1", "value1")
            .put("key2", "value2")
        val updated = original.remove("key1")

        assertEquals("value1", original.get("key1")) // Original unchanged
        assertNull(updated.get("key1"))
        assertEquals("value2", updated.get("key2")) // Other keys preserved
    }

    @Test
    fun testRemoveFailureReturnsSameInstance() {
        val original = TraceStateImpl.EMPTY.put("key1", "value1")
        val result = original.remove("nonexistent")

        assertSame(original, result) // Same instance
    }

    @Test
    fun testPutValidatesKeyFormat() {
        val traceState = TraceStateImpl.EMPTY

        // Valid simple keys should work
        val result1 = traceState.put("key", "value") // starts with letter
        assertEquals("value", result1.get("key"))

        // Keys may start with a digit
        val result2 = traceState.put("1vendor", "test")
        assertEquals("test", result2.get("1vendor"))

        val result3 = traceState.put("a_b-c*d/e", "test") // allowed characters
        assertEquals("test", result3.get("a_b-c*d/e"))

        // Valid multi-tenant keys should work
        val result4 = traceState.put("tenant@system", "value") // basic multi-tenant
        assertEquals("value", result4.get("tenant@system"))

        val result5 = traceState.put("1tenant@system", "value") // tenant starts with digit
        assertEquals("value", result5.get("1tenant@system"))

        val result9 = traceState.put("tenant@", "value") // trailing @ is allowed
        assertEquals("value", result9.get("tenant@"))

        val result12 = traceState.put("tenant@system@extra", "value") // multiple @ symbols
        assertEquals("value", result12.get("tenant@system@extra"))

        // Invalid keys should return same instance
        val result6 = traceState.put("", "value") // empty key
        assertSame(traceState, result6)

        val result7 = traceState.put(" ", "value") // blank key
        assertSame(traceState, result7)

        val result8 = traceState.put("VENDOR", "value") // uppercase
        assertSame(traceState, result8)

        val result10 = traceState.put("@system", "value") // starts with @
        assertSame(traceState, result10)

        val result11 = traceState.put("tenant@System", "value") // system starts with uppercase
        assertSame(traceState, result11)

        val result13 = traceState.put("@", "value") // single @
        assertSame(traceState, result13)
    }

    @Test
    fun testPutValidatesKeyLengthLimit() {
        val traceState = TraceStateImpl.EMPTY

        // Valid simple key at max length (256 chars)
        val maxLengthKey = "a".repeat(256)
        val result1 = traceState.put(maxLengthKey, "value")
        assertEquals("value", result1.get(maxLengthKey))

        // Invalid simple key exceeding max length
        val tooLongKey = "a".repeat(257)
        val result2 = traceState.put(tooLongKey, "value")
        assertSame(traceState, result2)
    }

    @Test
    fun testPutValidatesValueLengthLimit() {
        val traceState = TraceStateImpl.EMPTY

        // Valid value at max length (256 chars)
        val maxLengthValue = "a".repeat(256)
        val result1 = traceState.put("key", maxLengthValue)
        assertEquals(maxLengthValue, result1.get("key"))

        // Invalid value exceeding max length
        val tooLongValue = "a".repeat(257)
        val result2 = traceState.put("key", tooLongValue)
        assertSame(traceState, result2)
    }

    @Test
    fun testTrailingWhitespace() {
        val traceState = TraceStateImpl.EMPTY
        val result = traceState.put("key", "value ")
        assertSame(traceState, result)

        // Leading space is fine as long as it ends with nblk-chr
        val leadingSpace = traceState.put("key", " value")
        assertEquals(" value", leadingSpace.get("key"))
    }

    @Test
    fun testMaxEntries() {
        var traceState = TraceStateImpl.EMPTY
        for (i in 1..32) {
            traceState = traceState.put("key$i", "value$i")
        }
        assertEquals(32, traceState.asMap().size)

        // Adding a 33rd unique key places it first and removes the right-most entry (key1)
        val result = traceState.put("key33", "value33")
        val keysAfterPut = result.asMap().keys.toList()
        assertEquals(32, keysAfterPut.size)
        assertEquals("key33", keysAfterPut.first())
        assertEquals("value33", result.get("key33"))
        assertNull(result.get("key1"))
        assertEquals("value2", result.get("key2"))

        // Updating an existing key moves it to the front without evicting any entry
        val updated = traceState.put("key1", "newvalue")
        val keysAfterUpdate = updated.asMap().keys.toList()
        assertEquals(32, keysAfterUpdate.size)
        assertEquals("key1", keysAfterUpdate.first())
        assertEquals("newvalue", updated.get("key1"))
    }

    @Test
    fun testPutAppliesOnlyTotalKeyLengthLimitToKeysWithAtSigns() {
        val traceState = TraceStateImpl.EMPTY

        // Total key length is limited to 256 characters
        val longTenant = "a".repeat(241)
        val longSystem = "a".repeat(14)
        val validLongKey = "$longTenant@$longSystem"
        val result1 = traceState.put(validLongKey, "value")
        assertEquals("value", result1.get(validLongKey))

        // The parts around @ have no separate length limits
        val longTenantKey = "${"a".repeat(242)}@system"
        val result2 = traceState.put(longTenantKey, "value")
        assertEquals("value", result2.get(longTenantKey))

        val longSystemKey = "tenant@${"a".repeat(15)}"
        val result3 = traceState.put(longSystemKey, "value")
        assertEquals("value", result3.get(longSystemKey))

        assertSame(traceState, traceState.put("${validLongKey}a", "value"))
    }

    @Test
    fun testPutMovesModifiedKeyToFront() {
        // Per W3C spec: modified keys MUST be moved to the beginning (left) of the list
        val traceState = TraceStateImpl.EMPTY
            .put("key1", "value1")
            .put("key2", "value2")
            .put("key3", "value3")

        // After initial puts, order is: key3, key2, key1 (most recent first)
        // Update key2 - it should move to the front
        val updated = traceState.put("key2", "new-value2")

        // Verify the value was updated
        assertEquals("new-value2", updated.get("key2"))
        assertEquals("value1", updated.get("key1"))
        assertEquals("value3", updated.get("key3"))

        // Verify iteration order: modified key first, then preserved relative order of others
        val entries = updated.asMap().entries.toList()
        assertEquals("key2", entries[0].key)
        assertEquals("key3", entries[1].key)
        assertEquals("key1", entries[2].key)
    }

    @Test
    fun testPutAddsNewKeyToFront() {
        // Per W3C spec: new key/value pairs SHOULD be added to the beginning of the list
        val traceState = TraceStateImpl.EMPTY
            .put("key1", "value1")
            .put("key2", "value2")

        // Add new key - it should be at the front
        val updated = traceState.put("key3", "value3")

        // Verify the value was added
        assertEquals("value3", updated.get("key3"))
        assertEquals("value1", updated.get("key1"))
        assertEquals("value2", updated.get("key2"))

        // Verify iteration order: new key should be first
        // Since successive put() calls each move the new key to front,
        // the order is key3 (most recent), key2, key1
        val entries = updated.asMap().entries.toList()
        assertEquals("key3", entries[0].key)
        assertEquals("key2", entries[1].key)
        assertEquals("key1", entries[2].key)
    }

    @Test
    fun testPutPreservesOrderOfUnmodifiedKeys() {
        // Per W3C spec: order of unmodified key/value pairs MUST be preserved
        val traceState = TraceStateImpl.EMPTY
            .put("key1", "value1")
            .put("key2", "value2")
            .put("key3", "value3")
            .put("key4", "value4")

        // After the initial puts, the order is: key4, key3, key2, key1 (most recent first)
        // Update key2 - it should move to front, preserving relative order of others
        val updated = traceState.put("key2", "new-value2")

        val entries = updated.asMap().entries.toList()
        assertEquals("key2", entries[0].key) // Modified key moved to front
        assertEquals("key4", entries[1].key) // Preserved relative order
        assertEquals("key3", entries[2].key) // Preserved relative order
        assertEquals("key1", entries[3].key) // Preserved relative order
    }

    @Test
    fun testPutMultipleUpdatesMoveEachToFront() {
        val traceState = TraceStateImpl.EMPTY
            .put("key1", "value1")
            .put("key2", "value2")
            .put("key3", "value3")

        // After initial puts, order is: key3, key2, key1 (most recent first)
        // Update key3 - should move to front (already at front, but this is the operation)
        val updated1 = traceState.put("key3", "new-value3")
        var entries = updated1.asMap().entries.toList()
        assertEquals("key3", entries[0].key)
        assertEquals("key2", entries[1].key)
        assertEquals("key1", entries[2].key)

        // Update key1 - should move to front
        val updated2 = updated1.put("key1", "new-value1")
        entries = updated2.asMap().entries.toList()
        assertEquals("key1", entries[0].key)
        assertEquals("key3", entries[1].key)
        assertEquals("key2", entries[2].key)
    }

    @Test
    fun testRemovePreservesOrder() {
        val traceState = TraceStateImpl.EMPTY
            .put("key1", "value1")
            .put("key2", "value2")
            .put("key3", "value3")

        // After initial puts, order is: key3, key2, key1 (most recent first)
        // Remove key2 - should preserve order of remaining keys
        val updated = traceState.remove("key2")

        assertEquals(2, updated.asMap().size)
        assertNull(updated.get("key2"))
        assertEquals("value1", updated.get("key1"))
        assertEquals("value3", updated.get("key3"))

        // Verify iteration order is preserved: key3, key1
        val entries = updated.asMap().entries.toList()
        assertEquals("key3", entries[0].key)
        assertEquals("key1", entries[1].key)
    }

    @Test
    fun testEqualWhenEntriesMatch() {
        val a = TraceStateImpl.EMPTY.put("key1", "value1").put("key2", "value2")
        val b = TraceStateImpl.EMPTY.put("key1", "value1").put("key2", "value2")
        assertEquals(a, b)
        assertEquals(a.hashCode(), b.hashCode())
    }

    @Test
    fun testNotEqualWhenOrderDiffers() {
        val a = TraceStateImpl.EMPTY.put("key1", "value1").put("key2", "value2")
        val b = TraceStateImpl.EMPTY.put("key2", "value2").put("key1", "value1")
        assertNotEquals(a, b)
    }

    @Test
    fun testNotEqualWhenValueDiffers() {
        val a = TraceStateImpl.EMPTY.put("key", "value1")
        val b = TraceStateImpl.EMPTY.put("key", "value2")
        assertNotEquals(a, b)
    }

    @Test
    fun testPutThenRemoveEqualsOriginal() {
        val original = TraceStateImpl.EMPTY.put("key1", "value1")
        assertEquals(original, original.put("key2", "value2").remove("key2"))
        assertEquals(TraceStateImpl.EMPTY, original.remove("key1"))
    }

    @Test
    fun testAsMapHandlesThrowingImplementation() {
        val throwingTraceState = object : TraceState {
            override fun get(key: String): String? = null

            override fun asMap(): Map<String, String> {
                error("Custom implementation throws")
            }

            override fun put(key: String, value: String): TraceState = this

            override fun remove(key: String): TraceState = this
        }

        // Should return empty map instead of throwing when used in TraceStateMarshaller
        val marshaller = TraceStateMarshaller(throwingTraceState)
        val encoded = marshaller.encode()
        // Empty tracestate encodes to empty string
        assertEquals("", encoded)
    }

    @Test
    fun testAsMapPreservesNormalBehavior() {
        val normalTraceState = TraceStateImpl.EMPTY
            .put("key1", "value1")
            .put("key2", "value2")

        // Normal tracestate should still work correctly
        val marshaller = TraceStateMarshaller(normalTraceState)
        val encoded = marshaller.encode()
        // Should contain the key-value pairs
        assertTrue(encoded.contains("key1=value1"))
        assertTrue(encoded.contains("key2=value2"))
    }
}
