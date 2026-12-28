package io.opentelemetry.kotlin.export

import io.opentelemetry.kotlin.FakeInstrumentationScopeInfo
import io.opentelemetry.kotlin.attributes.AnyValue
import io.opentelemetry.kotlin.error.FakeSdkErrorHandler
import io.opentelemetry.kotlin.error.NoopSdkErrorHandler
import io.opentelemetry.kotlin.factory.hexToByteArray
import io.opentelemetry.kotlin.logging.SeverityNumber
import io.opentelemetry.kotlin.logging.data.FakeLogRecordData
import io.opentelemetry.kotlin.resource.FakeResource
import io.opentelemetry.kotlin.tracing.FakeSpanContext
import io.opentelemetry.kotlin.tracing.FakeTraceFlags
import io.opentelemetry.kotlin.tracing.FakeTraceState
import io.opentelemetry.kotlin.tracing.SpanKind
import io.opentelemetry.kotlin.tracing.StatusData
import io.opentelemetry.kotlin.tracing.TraceState
import io.opentelemetry.kotlin.tracing.data.FakeSpanData
import io.opentelemetry.kotlin.tracing.data.FakeSpanEventData
import io.opentelemetry.kotlin.tracing.data.FakeSpanLinkData
import io.opentelemetry.kotlin.tracing.data.SpanData
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.double
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

internal class OtlpJsonFileEncodingTest {

    @Test
    fun testSpanIsEncodedAsOtlpTracesData() {
        val span = FakeSpanData(
            name = "GET /cart",
            status = StatusData.Error("boom"),
            spanContext = FakeSpanContext.VALID,
            spanKind = SpanKind.SERVER,
            startTimestamp = 1000,
            endTimestamp = 2000,
            resource = FakeResource(
                attributes = mapOf("service.name" to "checkout"),
                schemaUrl = "https://resource-schema",
            ),
            instrumentationScopeInfo = FakeInstrumentationScopeInfo(
                name = "scope",
                version = "1.0",
                schemaUrl = "https://scope-schema",
                attributes = mapOf("scope.enabled" to true),
                droppedAttributesCount = 2,
            ),
            attributes = mapOf(
                "http.method" to "GET",
                "count" to 3L,
                "ratio" to 1.5,
                "items" to listOf("a", "b"),
                "payload" to byteArrayOf(1, 2, 3),
            ),
            events = listOf(
                FakeSpanEventData(
                    name = "event",
                    timestamp = 1500,
                    attributes = mapOf("event.value" to 4L),
                ),
            ),
            links = listOf(FakeSpanLinkData(spanContext = FakeSpanContext.VALID)),
            droppedEventsCount = 1,
            droppedLinksCount = 2,
            droppedAttributesCount = 3,
            spanType = "http.server.request",
        )

        val root = Json.parseToJsonElement(OtlpJsonSpanEncoder(NoopSdkErrorHandler).encode(span)).jsonObject
        val resourceSpans = root.getValue("resourceSpans").jsonArray.single().jsonObject
        assertEquals("https://resource-schema", resourceSpans.getValue("schemaUrl").jsonPrimitive.content)
        assertEquals(
            "checkout",
            resourceSpans.getValue("resource").jsonObject.getValue("attributes").jsonArray.attributeValue("service.name")
                .getValue("stringValue").jsonPrimitive.content,
        )

        val scopeSpans = resourceSpans.getValue("scopeSpans").jsonArray.single().jsonObject
        assertEquals("https://scope-schema", scopeSpans.getValue("schemaUrl").jsonPrimitive.content)
        val scope = scopeSpans.getValue("scope").jsonObject
        assertEquals("scope", scope.getValue("name").jsonPrimitive.content)
        assertEquals("1.0", scope.getValue("version").jsonPrimitive.content)
        assertEquals(2, scope.getValue("droppedAttributesCount").jsonPrimitive.int)
        assertTrue(scope.getValue("attributes").jsonArray.attributeValue("scope.enabled").getValue("boolValue").jsonPrimitive.boolean)

        val encodedSpan = scopeSpans.getValue("spans").jsonArray.single().jsonObject
        assertEquals("12345678901234567890123456789012", encodedSpan.getValue("traceId").jsonPrimitive.content)
        assertEquals("1234567890123456", encodedSpan.getValue("spanId").jsonPrimitive.content)
        assertEquals("foo=bar", encodedSpan.getValue("traceState").jsonPrimitive.content)
        assertEquals(1, encodedSpan.getValue("flags").jsonPrimitive.int)
        assertEquals("GET /cart", encodedSpan.getValue("name").jsonPrimitive.content)
        assertEquals(2, encodedSpan.getValue("kind").jsonPrimitive.int)
        assertEquals("1000", encodedSpan.getValue("startTimeUnixNano").jsonPrimitive.content)
        assertEquals("2000", encodedSpan.getValue("endTimeUnixNano").jsonPrimitive.content)
        assertEquals(3, encodedSpan.getValue("droppedAttributesCount").jsonPrimitive.int)
        assertEquals(1, encodedSpan.getValue("droppedEventsCount").jsonPrimitive.int)
        assertEquals(2, encodedSpan.getValue("droppedLinksCount").jsonPrimitive.int)
        assertEquals("http.server.request", encodedSpan.getValue("type").jsonPrimitive.content)
        assertEquals(2, encodedSpan.getValue("status").jsonObject.getValue("code").jsonPrimitive.int)
        assertEquals("boom", encodedSpan.getValue("status").jsonObject.getValue("message").jsonPrimitive.content)

        val attributes = encodedSpan.getValue("attributes").jsonArray
        assertEquals("GET", attributes.attributeValue("http.method").getValue("stringValue").jsonPrimitive.content)
        assertEquals("3", attributes.attributeValue("count").getValue("intValue").jsonPrimitive.content)
        assertEquals(1.5, attributes.attributeValue("ratio").getValue("doubleValue").jsonPrimitive.double)
        val items = attributes.attributeValue("items").getValue("arrayValue").jsonObject
            .getValue("values").jsonArray
        assertEquals(listOf("a", "b"), items.map { it.jsonObject.getValue("stringValue").jsonPrimitive.content })
        assertEquals("AQID", attributes.attributeValue("payload").getValue("bytesValue").jsonPrimitive.content)

        val event = encodedSpan.getValue("events").jsonArray.single().jsonObject
        assertEquals("1500", event.getValue("timeUnixNano").jsonPrimitive.content)
        assertEquals("event", event.getValue("name").jsonPrimitive.content)
        assertEquals(
            "4",
            event.getValue("attributes").jsonArray.attributeValue("event.value")
                .getValue("intValue").jsonPrimitive.content,
        )

        val link = encodedSpan.getValue("links").jsonArray.single().jsonObject
        assertEquals("12345678901234567890123456789012", link.getValue("traceId").jsonPrimitive.content)
        assertEquals("1234567890123456", link.getValue("spanId").jsonPrimitive.content)
        assertEquals(257, link.getValue("flags").jsonPrimitive.int)
    }

    @Test
    fun testLogRecordIsEncodedAsOtlpLogsData() {
        val logRecord = FakeLogRecordData(
            timestamp = 1000,
            observedTimestamp = 2000,
            severityNumber = SeverityNumber.WARN,
            severityText = "WARN",
            body = "hello",
            eventName = "event.name",
            attributes = mapOf("answer" to 42L, "flag" to false),
            spanContext = FakeSpanContext.VALID,
            resource = FakeResource(attributes = mapOf("service.name" to "checkout")),
            instrumentationScopeInfo = FakeInstrumentationScopeInfo(name = "logger"),
            droppedAttributesCount = 1,
        )

        val root = Json.parseToJsonElement(OtlpJsonLogRecordEncoder(NoopSdkErrorHandler).encode(logRecord)).jsonObject
        val resourceLogs = root.getValue("resourceLogs").jsonArray.single().jsonObject
        assertEquals(
            "checkout",
            resourceLogs.getValue("resource").jsonObject.getValue("attributes").jsonArray.attributeValue("service.name")
                .getValue("stringValue").jsonPrimitive.content,
        )
        val scopeLogs = resourceLogs.getValue("scopeLogs").jsonArray.single().jsonObject
        val scope = scopeLogs.getValue("scope").jsonObject
        assertEquals("logger", scope.getValue("name").jsonPrimitive.content)

        val encodedLog = scopeLogs.getValue("logRecords").jsonArray.single().jsonObject
        assertEquals("1000", encodedLog.getValue("timeUnixNano").jsonPrimitive.content)
        assertEquals("2000", encodedLog.getValue("observedTimeUnixNano").jsonPrimitive.content)
        assertEquals(13, encodedLog.getValue("severityNumber").jsonPrimitive.int)
        assertEquals("WARN", encodedLog.getValue("severityText").jsonPrimitive.content)
        assertEquals("hello", encodedLog.getValue("body").jsonObject.getValue("stringValue").jsonPrimitive.content)
        assertEquals("event.name", encodedLog.getValue("eventName").jsonPrimitive.content)
        assertEquals("12345678901234567890123456789012", encodedLog.getValue("traceId").jsonPrimitive.content)
        assertEquals("1234567890123456", encodedLog.getValue("spanId").jsonPrimitive.content)
        assertEquals(1, encodedLog.getValue("flags").jsonPrimitive.int)
        assertEquals(1, encodedLog.getValue("droppedAttributesCount").jsonPrimitive.int)

        val attributes = encodedLog.getValue("attributes").jsonArray
        assertEquals("42", attributes.attributeValue("answer").getValue("intValue").jsonPrimitive.content)
        assertFalse(attributes.attributeValue("flag").getValue("boolValue").jsonPrimitive.boolean)
    }

    @Test
    fun testUnsetSpanStatusAndInvalidIdsAreOmitted() {
        val span = object : SpanData by FakeSpanData(
            status = StatusData.Unset,
            spanContext = FakeSpanContext.INVALID,
            events = emptyList(),
            links = emptyList(),
        ) {
            override val endTimestamp: Long? = null
        }

        val root = Json.parseToJsonElement(OtlpJsonSpanEncoder(NoopSdkErrorHandler).encode(span)).jsonObject
        val encodedSpan = root.getValue("resourceSpans").jsonArray.single().jsonObject
            .getValue("scopeSpans").jsonArray.single().jsonObject
            .getValue("spans").jsonArray.single().jsonObject

        assertEquals("00000000000000000000000000000000", encodedSpan.getValue("traceId").jsonPrimitive.content)
        assertFalse(encodedSpan.containsKey("endTimeUnixNano"))
        assertFalse(encodedSpan.containsKey("status"))
        assertFalse(encodedSpan.containsKey("events"))
        assertFalse(encodedSpan.containsKey("links"))
    }

    @Test
    fun testLogRecordWithOnlyTraceIdKeepsTraceId() {
        val logRecord = FakeLogRecordData(
            spanContext = FakeSpanContext(traceIdBytes = "12345678901234567890123456789012".hexToByteArray()),
        )

        val root = Json.parseToJsonElement(OtlpJsonLogRecordEncoder(NoopSdkErrorHandler).encode(logRecord)).jsonObject
        val encodedLog = root.getValue("resourceLogs").jsonArray.single().jsonObject
            .getValue("scopeLogs").jsonArray.single().jsonObject
            .getValue("logRecords").jsonArray.single().jsonObject

        assertEquals("12345678901234567890123456789012", encodedLog.getValue("traceId").jsonPrimitive.content)
        assertFalse(encodedLog.containsKey("spanId"))
    }

    @Test
    fun testThrowingTraceStateIsReported() {
        val failure = IllegalStateException("broken trace state")
        val traceState = object : TraceState by FakeTraceState() {
            override fun asMap(): Map<String, String> = throw failure
        }
        val spanContext = FakeSpanContext(
            traceIdBytes = "12345678901234567890123456789012".hexToByteArray(),
            spanIdBytes = "1234567890123456".hexToByteArray(),
            traceState = traceState,
        )
        val errorHandler = FakeSdkErrorHandler()
        val span = FakeSpanData(
            spanContext = spanContext,
            links = listOf(FakeSpanLinkData(spanContext = spanContext)),
        )

        val root = Json.parseToJsonElement(OtlpJsonSpanEncoder(errorHandler).encode(span)).jsonObject
        val encodedSpan = root.getValue("resourceSpans").jsonArray.single().jsonObject
            .getValue("scopeSpans").jsonArray.single().jsonObject
            .getValue("spans").jsonArray.single().jsonObject

        assertFalse(encodedSpan.containsKey("traceState"))
        assertFalse(encodedSpan.getValue("links").jsonArray.single().jsonObject.containsKey("traceState"))
        assertEquals(2, errorHandler.userCodeErrors.size)
        assertTrue(errorHandler.userCodeErrors.all { it.cause === failure })
    }

    @Test
    fun testThrowingLogBodyIsReportedAndOmitted() {
        val failure = IllegalStateException("broken body")
        val badBody = object {
            override fun toString(): String = throw failure
        }
        val errorHandler = FakeSdkErrorHandler()
        val log = FakeLogRecordData(
            body = badBody,
            severityText = "ERROR",
            attributes = mapOf("keep" to "yes"),
        )

        val root = Json.parseToJsonElement(OtlpJsonLogRecordEncoder(errorHandler).encode(log)).jsonObject
        val encodedLog = root.getValue("resourceLogs").jsonArray.single().jsonObject
            .getValue("scopeLogs").jsonArray.single().jsonObject
            .getValue("logRecords").jsonArray.single().jsonObject

        assertFalse(encodedLog.containsKey("body"))
        assertEquals("ERROR", encodedLog.getValue("severityText").jsonPrimitive.content)
        assertEquals(
            "yes",
            encodedLog.getValue("attributes").jsonArray.attributeValue("keep").getValue("stringValue").jsonPrimitive.content
        )
        assertEquals(1, errorHandler.userCodeErrors.size)
        assertTrue(errorHandler.userCodeErrors.single().cause === failure)
    }

    @Test
    fun testRecursiveAnyValuesAndSpecialDoubles() {
        val nested = AnyValue.MapValue(
            mapOf(
                "list" to AnyValue.ListValue(
                    listOf(
                        AnyValue.NullValue,
                        AnyValue.DoubleValue(Double.NaN),
                        AnyValue.DoubleValue(Double.POSITIVE_INFINITY),
                        AnyValue.DoubleValue(Double.NEGATIVE_INFINITY),
                    )
                ),
                "inner" to AnyValue.MapValue(mapOf("flag" to AnyValue.BoolValue(true))),
            )
        )
        val log = FakeLogRecordData(
            body = nested,
            attributes = mapOf(
                "nan" to Double.NaN,
                "posInf" to Double.POSITIVE_INFINITY,
                "negInf" to Double.NEGATIVE_INFINITY,
                "nested" to nested,
            ),
        )

        val root = Json.parseToJsonElement(OtlpJsonLogRecordEncoder(NoopSdkErrorHandler).encode(log)).jsonObject
        val encodedLog = root.getValue("resourceLogs").jsonArray.single().jsonObject
            .getValue("scopeLogs").jsonArray.single().jsonObject
            .getValue("logRecords").jsonArray.single().jsonObject

        val bodyEntries = encodedLog.getValue("body").jsonObject.getValue("kvlistValue").jsonObject.getValue("values").jsonArray
        val listItems = bodyEntries.attributeValue("list").getValue("arrayValue").jsonObject.getValue("values").jsonArray
        assertEquals(JsonObject(emptyMap()), listItems[0].jsonObject)
        assertEquals("NaN", listItems[1].jsonObject.getValue("doubleValue").jsonPrimitive.content)
        assertTrue(listItems[1].jsonObject.getValue("doubleValue").jsonPrimitive.isString)
        assertEquals("Infinity", listItems[2].jsonObject.getValue("doubleValue").jsonPrimitive.content)
        assertEquals("-Infinity", listItems[3].jsonObject.getValue("doubleValue").jsonPrimitive.content)
        val innerEntries = bodyEntries.attributeValue("inner").getValue("kvlistValue").jsonObject.getValue("values").jsonArray
        assertEquals(true, innerEntries.attributeValue("flag").getValue("boolValue").jsonPrimitive.boolean)

        val attrs = encodedLog.getValue("attributes").jsonArray
        assertEquals("NaN", attrs.attributeValue("nan").getValue("doubleValue").jsonPrimitive.content)
        assertTrue(attrs.attributeValue("nan").getValue("doubleValue").jsonPrimitive.isString)
        assertEquals("Infinity", attrs.attributeValue("posInf").getValue("doubleValue").jsonPrimitive.content)
        assertEquals("-Infinity", attrs.attributeValue("negInf").getValue("doubleValue").jsonPrimitive.content)
        assertTrue(attrs.attributeValue("nested").containsKey("kvlistValue"))
    }

    @Test
    fun testParentLinkAndTraceFlagEncoding() {
        val traceId = "12345678901234567890123456789012".hexToByteArray()
        val spanId = "1234567890123456".hexToByteArray()
        val parentId = "abcdef0123456789".hexToByteArray()

        val unsampledSpan = FakeSpanData(
            spanContext = FakeSpanContext(
                traceIdBytes = traceId,
                spanIdBytes = spanId,
                traceFlags = FakeTraceFlags(isSampled = false, isRandom = false),
            ),
            parent = FakeSpanContext.INVALID,
        )
        val unsampledJson = Json.parseToJsonElement(OtlpJsonSpanEncoder(NoopSdkErrorHandler).encode(unsampledSpan)).jsonObject
            .getValue("resourceSpans").jsonArray.single().jsonObject
            .getValue("scopeSpans").jsonArray.single().jsonObject
            .getValue("spans").jsonArray.single().jsonObject
        assertFalse(unsampledJson.containsKey("parentSpanId"))
        assertFalse(unsampledJson.containsKey("flags"))

        val localParentSpan = FakeSpanData(
            spanContext = FakeSpanContext(
                traceIdBytes = traceId,
                spanIdBytes = spanId,
                traceFlags = FakeTraceFlags(isSampled = false, isRandom = true),
            ),
            parent = FakeSpanContext(traceIdBytes = traceId, spanIdBytes = parentId, isRemote = false),
            links = listOf(
                FakeSpanLinkData(
                    spanContext = FakeSpanContext(
                        traceIdBytes = traceId,
                        spanIdBytes = parentId,
                        traceFlags = FakeTraceFlags(isSampled = true, isRandom = false),
                        isRemote = false,
                    )
                ),
                FakeSpanLinkData(
                    spanContext = FakeSpanContext(
                        traceIdBytes = traceId,
                        spanIdBytes = parentId,
                        traceFlags = FakeTraceFlags(isSampled = true, isRandom = true),
                        isRemote = true,
                    )
                ),
            ),
        )
        val localJson = Json.parseToJsonElement(OtlpJsonSpanEncoder(NoopSdkErrorHandler).encode(localParentSpan)).jsonObject
            .getValue("resourceSpans").jsonArray.single().jsonObject
            .getValue("scopeSpans").jsonArray.single().jsonObject
            .getValue("spans").jsonArray.single().jsonObject
        assertEquals("abcdef0123456789", localJson.getValue("parentSpanId").jsonPrimitive.content)
        assertEquals(0x102, localJson.getValue("flags").jsonPrimitive.int)
        val encodedLinks = localJson.getValue("links").jsonArray
        assertEquals(0x101, encodedLinks[0].jsonObject.getValue("flags").jsonPrimitive.int)
        assertEquals(0x303, encodedLinks[1].jsonObject.getValue("flags").jsonPrimitive.int)

        val remoteParentSpan = FakeSpanData(
            spanContext = FakeSpanContext(
                traceIdBytes = traceId,
                spanIdBytes = spanId,
                traceFlags = FakeTraceFlags(isSampled = true, isRandom = true),
            ),
            parent = FakeSpanContext(traceIdBytes = traceId, spanIdBytes = parentId, isRemote = true),
        )
        val remoteJson = Json.parseToJsonElement(OtlpJsonSpanEncoder(NoopSdkErrorHandler).encode(remoteParentSpan)).jsonObject
            .getValue("resourceSpans").jsonArray.single().jsonObject
            .getValue("scopeSpans").jsonArray.single().jsonObject
            .getValue("spans").jsonArray.single().jsonObject
        assertEquals("abcdef0123456789", remoteJson.getValue("parentSpanId").jsonPrimitive.content)
        assertEquals(0x303, remoteJson.getValue("flags").jsonPrimitive.int)
    }

    @Test
    fun testThrowingAttributeIsReportedAndOnlyThatAttributeIsOmitted() {
        val failure = IllegalStateException("broken attribute")
        val badValue = object {
            override fun toString(): String = throw failure
        }
        val errorHandler = FakeSdkErrorHandler()
        val span = FakeSpanData(
            name = "span",
            resource = FakeResource(attributes = mapOf("resource.bad" to badValue, "service.name" to "checkout")),
            instrumentationScopeInfo = FakeInstrumentationScopeInfo(
                name = "scope",
                attributes = mapOf("scope.bad" to badValue, "scope.keep" to "yes"),
            ),
            attributes = mapOf("span.bad" to badValue, "span.keep" to "yes"),
            events = listOf(
                FakeSpanEventData(name = "event", attributes = mapOf("event.bad" to badValue, "event.keep" to 1L)),
            ),
            links = listOf(
                FakeSpanLinkData(
                    spanContext = FakeSpanContext.VALID,
                    attributes = mapOf("link.bad" to badValue, "link.keep" to true),
                ),
            ),
        )

        val root = Json.parseToJsonElement(OtlpJsonSpanEncoder(errorHandler).encode(span)).jsonObject
        val resourceSpan = root.getValue("resourceSpans").jsonArray.single().jsonObject
        val resourceAttributes = resourceSpan.getValue("resource").jsonObject.getValue("attributes").jsonArray
        val scopeSpan = resourceSpan.getValue("scopeSpans").jsonArray.single().jsonObject
        val scopeAttributes = scopeSpan.getValue("scope").jsonObject.getValue("attributes").jsonArray
        val encodedSpan = scopeSpan.getValue("spans").jsonArray.single().jsonObject
        val spanAttributes = encodedSpan.getValue("attributes").jsonArray
        val eventAttributes = encodedSpan.getValue("events").jsonArray.single().jsonObject.getValue("attributes").jsonArray
        val linkAttributes = encodedSpan.getValue("links").jsonArray.single().jsonObject.getValue("attributes").jsonArray

        assertEquals("span", encodedSpan.getValue("name").jsonPrimitive.content)
        assertEquals(listOf("service.name"), resourceAttributes.attributeKeys())
        assertEquals(listOf("scope.keep"), scopeAttributes.attributeKeys())
        assertEquals(listOf("span.keep"), spanAttributes.attributeKeys())
        assertEquals(listOf("event.keep"), eventAttributes.attributeKeys())
        assertEquals(listOf("link.keep"), linkAttributes.attributeKeys())
        assertEquals(
            "yes",
            spanAttributes.attributeValue("span.keep").getValue("stringValue").jsonPrimitive.content,
        )
        assertEquals(5, errorHandler.userCodeErrors.size)
        assertTrue(errorHandler.userCodeErrors.all { it.cause === failure })

        val logErrorHandler = FakeSdkErrorHandler()
        val log = FakeLogRecordData(
            body = "hello",
            resource = FakeResource(attributes = mapOf("resource.bad" to badValue, "service.name" to "checkout")),
            instrumentationScopeInfo = FakeInstrumentationScopeInfo(
                name = "scope",
                attributes = mapOf("scope.bad" to badValue, "scope.keep" to "yes"),
            ),
            attributes = mapOf("log.keep" to "yes", "log.bad" to badValue),
        )

        val logRoot = Json.parseToJsonElement(OtlpJsonLogRecordEncoder(logErrorHandler).encode(log)).jsonObject
        val resourceLog = logRoot.getValue("resourceLogs").jsonArray.single().jsonObject
        val scopeLog = resourceLog.getValue("scopeLogs").jsonArray.single().jsonObject
        val encodedLog = scopeLog.getValue("logRecords").jsonArray.single().jsonObject
        val logAttributes = encodedLog.getValue("attributes").jsonArray

        assertEquals("hello", encodedLog.getValue("body").jsonObject.getValue("stringValue").jsonPrimitive.content)
        assertEquals(
            listOf("service.name"),
            resourceLog.getValue("resource").jsonObject.getValue("attributes").jsonArray.attributeKeys(),
        )
        assertEquals(
            listOf("scope.keep"),
            scopeLog.getValue("scope").jsonObject.getValue("attributes").jsonArray.attributeKeys(),
        )
        assertEquals(listOf("log.keep"), logAttributes.attributeKeys())
        assertEquals(3, logErrorHandler.userCodeErrors.size)
        assertTrue(logErrorHandler.userCodeErrors.all { it.cause === failure })
    }

    private fun JsonArray.attributeValue(key: String): JsonObject =
        single { it.jsonObject.getValue("key").jsonPrimitive.content == key }
            .jsonObject.getValue("value").jsonObject

    private fun JsonArray.attributeKeys(): List<String> =
        map { it.jsonObject.getValue("key").jsonPrimitive.content }
}
