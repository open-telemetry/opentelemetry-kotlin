package io.opentelemetry.kotlin.tracing

import io.opentelemetry.kotlin.ExperimentalApi
import io.opentelemetry.kotlin.error.RecordingSdkErrorHandler
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

@OptIn(ExperimentalApi::class)
internal class SpanContextEntrypointTest {

    private val errorHandler = RecordingSdkErrorHandler()

    @BeforeTest
    fun setUp() {
        errorHandler.install()
    }

    @AfterTest
    fun tearDown() {
        errorHandler.uninstall()
    }

    private val traceId = "12345678901234567890123456789012"
    private val spanId = "1234567890123456"
    private val invalidTraceId = "00000000000000000000000000000000"
    private val invalidSpanId = "0000000000000000"

    @Test
    fun testInvalidSpanContext() {
        val spanContext = SpanContext.invalid
        assertSame(spanContext, SpanContext.invalid)
        assertEquals(invalidTraceId, spanContext.traceId)
        assertEquals(invalidSpanId, spanContext.spanId)
        assertFalse(spanContext.traceFlags.isSampled)
        assertFalse(spanContext.isSampled)
        assertFalse(spanContext.traceFlags.isRandom)
        assertTrue(spanContext.traceState.asMap().isEmpty())
        assertFalse(spanContext.isValid)
        assertFalse(spanContext.isRemote)
    }

    @Test
    fun testTraceStateInfixTo() {
        val spanContext = SpanContext.create(traceId, spanId) {
            traceState {
                "vendor" to "abc"
                "other" to "x"
                "INVALID" to "ignored"
                put("vendor", "replaced")
            }
        }
        assertEquals(mapOf("vendor" to "replaced", "other" to "x"), spanContext.traceState.asMap())
        assertEquals(listOf("vendor", "other"), spanContext.traceState.asMap().keys.toList())
    }

    @Test
    fun testIsSampledMatchesTraceFlags() {
        listOf(true, false).forEach { sampled ->
            val spanContext = SpanContext.create(traceId, spanId) { isSampled = sampled }
            assertEquals(sampled, spanContext.isSampled)
            assertEquals(spanContext.traceFlags.isSampled, spanContext.isSampled)
        }
    }

    @Test
    fun `invalid IDs without an action return the shared invalid SpanContext`() {
        assertSame(SpanContext.invalid, SpanContext.create(invalidTraceId, spanId = "zz"))
    }

    @Test
    fun testDefaults() {
        val spanContext = SpanContext.create(traceId, spanId)
        assertEquals(traceId, spanContext.traceId)
        assertEquals(spanId, spanContext.spanId)
        assertEquals(SpanContext.invalid.traceFlags, spanContext.traceFlags)
        assertSame(SpanContext.invalid.traceState, spanContext.traceState)
        assertTrue(spanContext.isValid)
        assertFalse(spanContext.isRemote)
    }

    @Test
    fun testAllZeroIdsAreInvalid() {
        assertFalse(SpanContext.create(invalidTraceId, spanId).isValid)
        assertFalse(SpanContext.create(traceId, invalidSpanId).isValid)
        assertFalse(SpanContext.create(ByteArray(16), ByteArray(8)).isValid)
    }

    @Test
    fun testInvalidIdsAreReplacedWithZeros() {
        listOf(
            "123" to "456",
            "zzzzzzzzzzzzzzzzzzzzzzzzzzzzzzzz" to "gggggggggggggggg",
            "invalid" to "bad",
        ).forEach { (traceId, spanId) ->
            val spanContext = SpanContext.create(traceId, spanId)
            assertEquals(invalidTraceId, spanContext.traceId)
            assertEquals(invalidSpanId, spanContext.spanId)
            assertFalse(spanContext.isValid)
        }
    }

    @Test
    fun testInvalidTraceIdDoesNotAffectSpanId() {
        val spanContext = SpanContext.create("bad", spanId)
        assertEquals(invalidTraceId, spanContext.traceId)
        assertEquals(spanId, spanContext.spanId)
    }

    @Test
    fun testWrongLengthBytesAreReplacedWithZeros() {
        val spanContext = SpanContext.create(ByteArray(4) { 1 }, ByteArray(0))
        assertEquals(invalidTraceId, spanContext.traceId)
        assertEquals(invalidSpanId, spanContext.spanId)
        assertEquals(16, spanContext.traceIdBytes.size)
        assertEquals(8, spanContext.spanIdBytes.size)
        assertFalse(spanContext.isValid)
    }

    @Test
    fun testUppercaseHexIsAccepted() {
        val traceId = "ABCDEF1234567890ABCDEF1234567890"
        val spanId = "ABCDEF1234567890"
        val spanContext = SpanContext.create(traceId, spanId)
        assertEquals(traceId.lowercase(), spanContext.traceId)
        assertEquals(spanId.lowercase(), spanContext.spanId)
        assertTrue(spanContext.isValid)
    }

    @Test
    fun testBytesOverload() {
        val traceIdBytes = ByteArray(16) { 1 }
        val spanIdBytes = ByteArray(8) { 2 }
        val spanContext = SpanContext.create(traceIdBytes, spanIdBytes) {
            isRemote = true
        }
        assertEquals("01".repeat(16), spanContext.traceId)
        assertEquals("02".repeat(8), spanContext.spanId)
        assertTrue(spanContext.isValid)
        assertTrue(spanContext.isRemote)
        assertEquals(SpanContext.create("01".repeat(16), "02".repeat(8)) { isRemote = true }, spanContext)
    }

    @Test
    fun testTraceFlags() {
        listOf(
            Pair(false, false),
            Pair(true, false),
            Pair(false, true),
            Pair(true, true),
        ).forEach { (sampled, random) ->
            val flags = SpanContext.create(traceId, spanId) {
                isSampled = sampled
                isRandom = random
            }.traceFlags
            assertEquals(sampled, flags.isSampled)
            assertEquals(random, flags.isRandom)
            assertSame(
                flags,
                SpanContext.create(traceId, spanId) {
                    isSampled = sampled
                    isRandom = random
                }.traceFlags
            )
        }
    }

    @Test
    fun testPropertiesPreservedWithInvalidIds() {
        val spanContext = SpanContext.create("invalid", "bad") {
            isSampled = true
            traceState { put("key", "value") }
        }
        assertFalse(spanContext.isValid)
        assertTrue(spanContext.traceFlags.isSampled)
        assertEquals(mapOf("key" to "value"), spanContext.traceState.asMap())
    }

    @Test
    fun testTraceStatePreservesInsertionOrder() {
        val traceState = SpanContext.create(traceId, spanId) {
            traceState {
                put("key1", "value1")
                put("key2", "value2")
                put("key3", "value3")
            }
        }.traceState
        assertEquals(listOf("key1", "key2", "key3"), traceState.asMap().keys.toList())
    }

    @Test
    fun testTraceStateDuplicateKeyReplacesValueInPlace() {
        val traceState = SpanContext.create(traceId, spanId) {
            traceState {
                put("key1", "value1")
                put("key2", "value2")
                put("key1", "updated")
            }
        }.traceState
        assertEquals(listOf("key1" to "updated", "key2" to "value2"), traceState.asMap().toList())
    }

    @Test
    fun testTraceStateDropsInvalidEntries() {
        val traceState = SpanContext.create(traceId, spanId) {
            traceState {
                put("VENDOR", "value")
                put("key", "value ")
                put("good", "value")
            }
        }.traceState
        assertEquals(mapOf("good" to "value"), traceState.asMap())
    }

    @Test
    fun testTraceStateDropsEntriesOverLimit() {
        val traceState = SpanContext.create(traceId, spanId) {
            traceState {
                for (i in 1..33) {
                    put("key$i", "value$i")
                }
            }
        }.traceState
        assertEquals(32, traceState.asMap().size)
        assertNull(traceState.get("key33"))
    }

    @Test
    fun testTraceStateLastCallWins() {
        val traceState = SpanContext.create(traceId, spanId) {
            traceState { put("key1", "value1") }
            traceState { put("key2", "value2") }
        }.traceState
        assertEquals(mapOf("key2" to "value2"), traceState.asMap())
    }

    @Test
    fun testEmptyTraceStateIsShared() {
        val spanContext = SpanContext.create(traceId, spanId) {
            traceState { }
        }
        assertSame(SpanContext.invalid.traceState, spanContext.traceState)
    }

    @Test
    fun testThrowingActionReturnsInvalidSpanContext() {
        val exc = IllegalStateException("boom")
        val spanContext = SpanContext.create(traceId, spanId) {
            isSampled = true
            throw exc
        }
        assertSame(SpanContext.invalid, spanContext)
        errorHandler.assertSingleUserCodeError(exc)
    }

    @Test
    fun testThrowingTraceStateActionReturnsInvalidSpanContext() {
        val exc = IllegalStateException("boom")
        val spanContext = SpanContext.create(traceId, spanId) {
            traceState { throw exc }
        }
        assertSame(SpanContext.invalid, spanContext)
        errorHandler.assertSingleUserCodeError(exc)
    }

    @Test
    fun testValidActionReportsNothing() {
        SpanContext.create(traceId, spanId) { isSampled = true }
        assertEquals(emptyList(), errorHandler.errors)
    }
}
