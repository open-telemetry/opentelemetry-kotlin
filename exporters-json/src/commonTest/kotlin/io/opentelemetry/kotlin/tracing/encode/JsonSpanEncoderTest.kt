package io.opentelemetry.kotlin.tracing.encode

import io.opentelemetry.kotlin.proto.collector.trace.v1.ExportTraceServiceRequest
import io.opentelemetry.kotlin.tracing.data.FakeSpanData
import io.opentelemetry.kotlin.tracing.export.toProtobufByteArray
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals

internal class JsonSpanEncoderTest {

    @Test
    fun `should encode spans as OTLP JSON TracesData matching protobuf encoder`() {
        val encoder = JsonSpanEncoder()
        val spans = listOf(FakeSpanData())

        val json = Json.parseToJsonElement(encoder.encode(spans)).jsonObject
        val proto = ExportTraceServiceRequest.ADAPTER.decode(spans.toProtobufByteArray())

        val jsonResourceSpans = json.getValue("resourceSpans").jsonArray
        assertEquals(proto.resource_spans.size, jsonResourceSpans.size)

        val jsonResourceSpan = jsonResourceSpans.first().jsonObject
        val protoResourceSpan = proto.resource_spans.first()
        assertEquals(protoResourceSpan.schema_url, jsonResourceSpan.getValue("schemaUrl").jsonPrimitive.content)

        val jsonScopeSpans = jsonResourceSpan.getValue("scopeSpans").jsonArray
        assertEquals(protoResourceSpan.scope_spans.size, jsonScopeSpans.size)

        val jsonScopeSpan = jsonScopeSpans.first().jsonObject
        val protoScopeSpan = protoResourceSpan.scope_spans.first()
        assertEquals(protoScopeSpan.schema_url, jsonScopeSpan.getValue("schemaUrl").jsonPrimitive.content)

        val jsonSpans = jsonScopeSpan.getValue("spans").jsonArray
        assertEquals(protoScopeSpan.spans.size, jsonSpans.size)

        val jsonSpan = jsonSpans.first().jsonObject
        val protoSpan = protoScopeSpan.spans.first()
        assertEquals(protoSpan.trace_id.hex(), jsonSpan.getValue("traceId").jsonPrimitive.content)
        assertEquals(protoSpan.span_id.hex(), jsonSpan.getValue("spanId").jsonPrimitive.content)
        assertEquals(protoSpan.name, jsonSpan.getValue("name").jsonPrimitive.content)
        assertEquals(protoSpan.kind.value, jsonSpan.getValue("kind").jsonPrimitive.int)
        assertEquals(true, jsonSpan.getValue("startTimeUnixNano").jsonPrimitive.isString)
        assertEquals(protoSpan.start_time_unix_nano.toString(), jsonSpan.getValue("startTimeUnixNano").jsonPrimitive.content)
        assertEquals(true, jsonSpan.getValue("endTimeUnixNano").jsonPrimitive.isString)
        assertEquals(protoSpan.end_time_unix_nano.toString(), jsonSpan.getValue("endTimeUnixNano").jsonPrimitive.content)
        assertEquals(protoSpan.flags, jsonSpan.getValue("flags").jsonPrimitive.int)
        assertEquals(protoSpan.type, jsonSpan.getValue("type").jsonPrimitive.content)
        assertEquals(protoSpan.dropped_attributes_count, jsonSpan.getValue("droppedAttributesCount").jsonPrimitive.int)
        assertEquals(protoSpan.dropped_events_count, jsonSpan.getValue("droppedEventsCount").jsonPrimitive.int)
        assertEquals(protoSpan.dropped_links_count, jsonSpan.getValue("droppedLinksCount").jsonPrimitive.int)
        assertEquals(protoSpan.status?.code?.value, jsonSpan.getValue("status").jsonObject.getValue("code").jsonPrimitive.int)
    }
}
