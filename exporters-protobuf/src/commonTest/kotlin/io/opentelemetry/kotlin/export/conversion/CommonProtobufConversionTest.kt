package io.opentelemetry.kotlin.export.conversion

import io.opentelemetry.kotlin.FakeInstrumentationScopeInfo
import io.opentelemetry.kotlin.error.ErrorRateLimiter
import io.opentelemetry.kotlin.error.FakeSdkErrorHandler
import io.opentelemetry.kotlin.error.setProcessSdkErrorHandler
import io.opentelemetry.kotlin.factory.hexToByteArray
import io.opentelemetry.kotlin.resource.FakeResource
import io.opentelemetry.kotlin.resource.Resource
import io.opentelemetry.kotlin.tracing.FakeTraceFlags
import io.opentelemetry.kotlin.tracing.TraceState
import io.opentelemetry.kotlin.proto.common.v1.InstrumentationScope
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.minutes
import kotlin.time.TestTimeSource

class CommonProtobufConversionTest {

    @BeforeTest
    fun setUp() {
        setProcessSdkErrorHandler(null)
    }

    @AfterTest
    fun tearDown() {
        setProcessSdkErrorHandler(null)
    }

    @Test
    fun testEmptyInstrumentationScopeConversion() {
        val obj = FakeInstrumentationScopeInfo("name", null, null, emptyMap())
        val protobuf = obj.toProtobuf()
        assertEquals(0, protobuf.attributes.size)
        assertEquals("name", protobuf.name)
        assertEquals("", protobuf.version)
        assertEquals(0, protobuf.dropped_attributes_count)
    }

    @Test
    fun testInstrumentationScopeDroppedAttributesCountConversion() {
        val obj = FakeInstrumentationScopeInfo(
            attributes = mapOf("foo" to "bar"),
            droppedAttributesCount = 2,
        )
        val protobuf = obj.toProtobuf()
        assertEquals(1, protobuf.attributes.size)
        assertEquals(2, protobuf.dropped_attributes_count)
    }

    @Test
    fun testInstrumentationConversionWithValues() {
        val obj = FakeInstrumentationScopeInfo(
            "custom_name",
            "0.1.0",
            "https://example.com/schema",
            mapOf("foo" to "bar")
        )
        val protobuf = obj.toProtobuf()
        assertEquals("custom_name", protobuf.name)
        assertEquals("0.1.0", protobuf.version)
        assertEquals(1, protobuf.attributes.size)
        val attribute = protobuf.attributes[0]
        assertEquals("foo", attribute.key)
        assertEquals("bar", attribute.value_?.string_value)
    }

    @Test
    fun testEmptyResourceConversion() {
        val obj = FakeResource(attributes = emptyMap())
        val protobuf = obj.toProtobuf()
        assertEquals(0, protobuf.attributes.size)
        assertEquals(0, protobuf.dropped_attributes_count)
    }

    @Test
    fun testResourceNonDefaultConversion() {
        val obj = FakeResource(
            attributes = mapOf(
                "string" to "foo"
            )
        )
        val protobuf = obj.toProtobuf()
        assertEquals(1, protobuf.attributes.size)
        assertEquals("foo", protobuf.attributes[0].value_?.string_value)
        assertEquals(0, protobuf.dropped_attributes_count)
    }

    @Test
    fun testInstrumentationScopeDeserialization() {
        val proto = InstrumentationScope(
            name = "test-scope",
            version = "1.0.0",
            attributes = emptyList()
        )
        val scope = proto.toInstrumentationScopeInfo("https://schema.url")
        assertEquals("test-scope", scope.name)
        assertEquals("1.0.0", scope.version)
        assertEquals("https://schema.url", scope.schemaUrl)
        assertEquals(0, scope.attributes.size)
        assertEquals(0, scope.droppedAttributesCount)
    }

    @Test
    fun testInstrumentationScopeDeserialization_droppedAttributesCount() {
        val proto = InstrumentationScope(
            name = "test-scope",
            dropped_attributes_count = 3,
        )
        val scope = proto.toInstrumentationScopeInfo(null)
        assertEquals(3, scope.droppedAttributesCount)
    }

    @Test
    fun testInstrumentationScopeDeserialization_emptyVersion() {
        val proto = InstrumentationScope(
            name = "test-scope",
            version = "",
            attributes = emptyList()
        )
        val scope = proto.toInstrumentationScopeInfo(null)
        assertNull(scope.version)
        assertNull(scope.schemaUrl)
    }

    @Test
    fun testInstrumentationScopeDeserialization_emptySchemaUrl() {
        val proto = InstrumentationScope(
            name = "test-scope",
            version = "1.0.0",
            attributes = emptyList()
        )
        val scope = proto.toInstrumentationScopeInfo("")
        assertNull(scope.schemaUrl)
    }

    @Test
    fun testResourceDeserialization() {
        val proto = io.opentelemetry.kotlin.proto.resource.v1.Resource(
            attributes = emptyList()
        )
        val resource = proto.toResource()
        assertEquals(0, resource.attributes.size)
    }

    @Test
    fun testResourceDeserialization_usesSchemaUrl() {
        val proto = io.opentelemetry.kotlin.proto.resource.v1.Resource(
            attributes = emptyList()
        )
        val resource = proto.toResource("https://example.com/schema")
        assertEquals("https://example.com/schema", resource.schemaUrl)
    }

    @Test
    fun testResourceDeserialization_emptySchemaUrlIsNull() {
        val proto = io.opentelemetry.kotlin.proto.resource.v1.Resource(
            attributes = emptyList()
        )
        val resource = proto.toResource("")
        assertNull(resource.schemaUrl)
    }

    @Test
    fun testResourceDeserialization_asNewResource() {
        val resource = deserializedResource()

        val newResource = resource.asNewResource {
            attributes["added"] = 5L
            schemaUrl = "https://example.com/schema"
        }

        assertEquals(mapOf<String, Any>("existing" to "value", "added" to 5L), newResource.attributes)
        assertEquals("https://example.com/schema", newResource.schemaUrl)
    }

    @Test
    fun testResourceDeserialization_asNewResourceLeavesOriginalUntouched() {
        val resource = deserializedResource()

        resource.asNewResource {
            attributes.clear()
            attributes["added"] = 5L
            schemaUrl = "https://example.com/schema"
        }

        assertEquals(mapOf<String, Any>("existing" to "value"), resource.attributes)
        assertNull(resource.schemaUrl)
    }

    @Test
    fun testResourceDeserialization_asNewResourceWithoutMutations() {
        val resource = deserializedResource()
        val copy = resource.asNewResource { }
        assertEquals(resource.attributes, copy.attributes)
        assertNull(copy.schemaUrl)
    }

    @Test
    fun testTraceFlagsConversion() {
        val flags = FakeTraceFlags(isSampled = true, isRandom = false)
        assertEquals(1, flags.toFlagsInt())
    }

    @Test
    fun testDeserializedSpanContext_valid() {
        val context = deserializedSpanContext(
            traceIdBytes = "12345678901234567890123456789012".hexToByteArray(),
            spanIdBytes = "1234567890123456".hexToByteArray(),
            flags = 1
        )
        assertTrue(context.isValid)
        assertTrue(context.traceFlags.isSampled)
        assertFalse(context.isRemote)
        assertEquals("12345678901234567890123456789012", context.traceId)
        assertEquals("1234567890123456", context.spanId)
    }

    @Test
    fun testDeserializedSpanContext_invalid() {
        val context = deserializedSpanContext(
            traceIdBytes = "00000000000000000000000000000000".hexToByteArray(),
            spanIdBytes = "0000000000000000".hexToByteArray()
        )
        assertFalse(context.isValid)
    }

    @Test
    fun testDeserializedSpanContext_remote() {
        val context = deserializedSpanContext(
            traceIdBytes = "12345678901234567890123456789012".hexToByteArray(),
            spanIdBytes = "1234567890123456".hexToByteArray(),
            flags = 1,
            isRemote = true
        )
        assertTrue(context.isRemote)
        assertTrue(context.traceFlags.isSampled)
    }

    @Test
    fun testDeserializedSpanContext_withTraceState() {
        val context = deserializedSpanContext(
            traceIdBytes = "12345678901234567890123456789012".hexToByteArray(),
            spanIdBytes = "1234567890123456".hexToByteArray(),
            traceStateString = "key1=value1,key2=value2"
        )
        assertEquals("value1", context.traceState.get("key1"))
        assertEquals("value2", context.traceState.get("key2"))
        assertEquals(2, context.traceState.asMap().size)
    }

    @Test
    fun testDeserializedSpanContext_emptyTraceState() {
        val context = deserializedSpanContext(
            traceIdBytes = "12345678901234567890123456789012".hexToByteArray(),
            spanIdBytes = "1234567890123456".hexToByteArray(),
            traceStateString = ""
        )
        assertEquals(0, context.traceState.asMap().size)
    }

    @Test
    fun testDeserializedSpanContext_malformedTraceState() {
        val context = deserializedSpanContext(
            traceIdBytes = "12345678901234567890123456789012".hexToByteArray(),
            spanIdBytes = "1234567890123456".hexToByteArray(),
            traceStateString = "foo=bar,nokey,baz=qux"
        )
        assertEquals(mapOf("foo" to "bar", "baz" to "qux"), context.traceState.asMap())
    }

    @Test
    fun testDeserializedSpanContext_traceStateWithTrailingSeparator() {
        val context = deserializedSpanContext(
            traceIdBytes = "12345678901234567890123456789012".hexToByteArray(),
            spanIdBytes = "1234567890123456".hexToByteArray(),
            traceStateString = "foo=bar,"
        )
        assertEquals(mapOf("foo" to "bar"), context.traceState.asMap())
    }

    @Test
    fun testDeserializedSpanContext_traceStateOfOnlySeparators() {
        val context = deserializedSpanContext(
            traceIdBytes = "12345678901234567890123456789012".hexToByteArray(),
            spanIdBytes = "1234567890123456".hexToByteArray(),
            traceStateString = ",,,"
        )
        assertEquals(0, context.traceState.asMap().size)
    }

    @Test
    fun testDeserializedTraceFlags_sampled() {
        val context = deserializedSpanContext(
            traceIdBytes = "12345678901234567890123456789012".hexToByteArray(),
            spanIdBytes = "1234567890123456".hexToByteArray(),
            flags = 0x01
        )
        assertTrue(context.traceFlags.isSampled)
        assertFalse(context.traceFlags.isRandom)
    }

    @Test
    fun testDeserializedTraceFlags_random() {
        val context = deserializedSpanContext(
            traceIdBytes = "12345678901234567890123456789012".hexToByteArray(),
            spanIdBytes = "1234567890123456".hexToByteArray(),
            flags = 0x02
        )
        assertFalse(context.traceFlags.isSampled)
        assertTrue(context.traceFlags.isRandom)
    }

    @Test
    fun testDeserializedTraceFlags_sampledAndRandom() {
        val context = deserializedSpanContext(
            traceIdBytes = "12345678901234567890123456789012".hexToByteArray(),
            spanIdBytes = "1234567890123456".hexToByteArray(),
            flags = 0x03
        )
        assertTrue(context.traceFlags.isSampled)
        assertTrue(context.traceFlags.isRandom)
    }

    @Test
    fun testDeserializedTraceState_put() {
        val state = deserializedTraceState("foo=bar")
        val next = state.put("baz", "qux")
        assertEquals(listOf("baz" to "qux", "foo" to "bar"), next.asMap().toList())
        assertEquals(mapOf("foo" to "bar"), state.asMap())
    }

    @Test
    fun testDeserializedTraceState_putOverwritesExistingKey() {
        val state = deserializedTraceState("foo=bar,baz=qux,other=value")
        val next = state.put("baz", "updated")
        assertEquals(listOf("baz" to "updated", "foo" to "bar", "other" to "value"), next.asMap().toList())
        assertEquals("foo=bar,baz=qux,other=value", state.toW3CString())
    }

    @Test
    fun testDeserializedTraceState_putInvalidKeyReturnsSameInstance() {
        val state = deserializedTraceState("foo=bar")
        assertSame(state, state.put("UPPERCASE", "value"))
        assertSame(state, state.put("", "value"))
        assertSame(state, state.put("@invalid", "value"))
    }

    @Test
    fun testDeserializedTraceState_putInvalidValueReturnsSameInstance() {
        val state = deserializedTraceState("foo=bar")
        assertSame(state, state.put("key", ""))
        assertSame(state, state.put("key", "has,comma"))
        assertSame(state, state.put("key", "trailing "))
    }

    @Test
    fun testDeserializedTraceState_putNewKeyAtMaxEntriesEvictsLastEntry() {
        val header = (0 until MAX_TRACE_STATE_ENTRIES).joinToString(",") { "key$it=value$it" }
        val state = deserializedTraceState(header)
        assertEquals(MAX_TRACE_STATE_ENTRIES, state.asMap().size)

        val next = state.put("extra", "value")
        assertEquals(MAX_TRACE_STATE_ENTRIES, next.asMap().size)
        assertEquals("extra" to "value", next.asMap().toList().first())
        assertNull(next.get("key31"))
    }

    @Test
    fun testDeserializedTraceState_putExistingKeyAtMaxEntriesIsAllowed() {
        val header = (0 until MAX_TRACE_STATE_ENTRIES).joinToString(",") { "key$it=value$it" }
        val state = deserializedTraceState(header)

        val next = state.put("key31", "updated")
        assertEquals(MAX_TRACE_STATE_ENTRIES, next.asMap().size)
        assertEquals("key31" to "updated", next.asMap().toList().first())
    }

    @Test
    fun testDeserializedTraceState_remove() {
        val state = deserializedTraceState("foo=bar,baz=qux")
        val next = state.remove("foo")

        assertEquals(mapOf("baz" to "qux"), next.asMap())

        // the original instance is unchanged
        assertEquals(mapOf("foo" to "bar", "baz" to "qux"), state.asMap())
    }

    @Test
    fun testDeserializedTraceState_removeUnknownKeyReturnsSameInstance() {
        val state = deserializedTraceState("foo=bar")
        assertSame(state, state.remove("unknown"))
    }

    @Test
    fun testDeserializedTraceState_putThenEncode() {
        val state = deserializedTraceState("foo=bar").put("baz", "qux")
        assertEquals("baz=qux,foo=bar", state.toW3CString())
    }

    @Test
    fun testTraceStateToW3CString() {
        val context = deserializedSpanContext(
            traceIdBytes = "12345678901234567890123456789012".hexToByteArray(),
            spanIdBytes = "1234567890123456".hexToByteArray(),
            traceStateString = "foo=bar,baz=qux"
        )
        val w3cString = context.traceState.toW3CString()
        assertTrue(w3cString.contains("foo=bar"))
        assertTrue(w3cString.contains("baz=qux"))
    }

    @Test
    fun testThrowingTraceStateReportsErrorAndRateLimits() {
        val handler = FakeSdkErrorHandler()
        check(setProcessSdkErrorHandler(handler))
        val timeSource = TestTimeSource()
        val interval = 1.minutes
        val attempts = 5
        val operation = "TraceState.toW3CString"
        val limiter = ErrorRateLimiter(minInterval = interval, timeSource = timeSource)
        val cause = IllegalStateException("broken tracestate")
        val throwingState = traceStateOf { throw cause }
        repeat(attempts) { assertEquals("", throwingState.toW3CString(limiter)) }
        assertEquals(1, handler.userCodeErrors.size)
        assertTrue(handler.userCodeErrors[0].message.contains(operation))
        assertSame(cause, handler.userCodeErrors[0].cause)

        val encodeCause = IllegalStateException("broken tracestate map")
        val hostileMap = object : AbstractMap<String, String>() {
            override val entries: Set<Map.Entry<String, String>> get() = throw encodeCause
        }
        val encodingFailureState = traceStateOf { hostileMap }
        timeSource += interval
        repeat(attempts) { assertEquals("", encodingFailureState.toW3CString(limiter)) }
        assertEquals(2, handler.userCodeErrors.size)
        assertTrue(handler.userCodeErrors[1].message.contains(operation))
        assertSame(encodeCause, handler.userCodeErrors[1].cause)
    }

    private fun traceStateOf(entries: () -> Map<String, String>): TraceState = object : TraceState {
        override fun get(key: String): String? = null
        override fun asMap(): Map<String, String> = entries()
        override fun put(key: String, value: String): TraceState = this
        override fun remove(key: String): TraceState = this
    }

    private fun deserializedResource(): Resource {
        val proto = io.opentelemetry.kotlin.proto.resource.v1.Resource(
            attributes = mapOf<String, Any>("existing" to "value").createKeyValues()
        )
        return proto.toResource()
    }

    private fun deserializedTraceState(header: String): TraceState = deserializedSpanContext(
        traceIdBytes = "12345678901234567890123456789012".hexToByteArray(),
        spanIdBytes = "1234567890123456".hexToByteArray(),
        traceStateString = header,
    ).traceState

    private companion object {
        private const val MAX_TRACE_STATE_ENTRIES = 32
    }
}