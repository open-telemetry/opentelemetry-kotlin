package io.opentelemetry.kotlin.logging.encode

import io.opentelemetry.kotlin.logging.data.FakeLogRecordData
import io.opentelemetry.kotlin.logging.export.toProtobufByteArray
import io.opentelemetry.kotlin.proto.collector.logs.v1.ExportLogsServiceRequest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals

internal class JsonLogRecordEncoderTest {

    @Test
    fun `should encode log records as OTLP JSON LogsData matching protobuf encoder`() {
        val encoder = JsonLogRecordEncoder()
        val logs = listOf(FakeLogRecordData())

        val json = Json.parseToJsonElement(encoder.encode(logs)).jsonObject
        val proto = ExportLogsServiceRequest.ADAPTER.decode(logs.toProtobufByteArray())

        val jsonResourceLogs = json.getValue("resourceLogs").jsonArray
        assertEquals(proto.resource_logs.size, jsonResourceLogs.size)

        val jsonResourceLog = jsonResourceLogs.first().jsonObject
        val protoResourceLog = proto.resource_logs.first()
        assertEquals(protoResourceLog.schema_url, jsonResourceLog.getValue("schemaUrl").jsonPrimitive.content)

        val jsonScopeLogs = jsonResourceLog.getValue("scopeLogs").jsonArray
        assertEquals(protoResourceLog.scope_logs.size, jsonScopeLogs.size)

        val jsonScopeLog = jsonScopeLogs.first().jsonObject
        val protoScopeLog = protoResourceLog.scope_logs.first()
        assertEquals(protoScopeLog.schema_url, jsonScopeLog.getValue("schemaUrl").jsonPrimitive.content)

        val jsonLogs = jsonScopeLog.getValue("logRecords").jsonArray
        assertEquals(protoScopeLog.log_records.size, jsonLogs.size)

        val jsonLog = jsonLogs.first().jsonObject
        val protoLog = protoScopeLog.log_records.first()
        assertEquals(true, jsonLog.getValue("timeUnixNano").jsonPrimitive.isString)
        assertEquals(protoLog.time_unix_nano.toString(), jsonLog.getValue("timeUnixNano").jsonPrimitive.content)
        assertEquals(true, jsonLog.getValue("observedTimeUnixNano").jsonPrimitive.isString)
        assertEquals(protoLog.observed_time_unix_nano.toString(), jsonLog.getValue("observedTimeUnixNano").jsonPrimitive.content)
        assertEquals(protoLog.severity_number.value, jsonLog.getValue("severityNumber").jsonPrimitive.int)
        assertEquals(protoLog.severity_text, jsonLog.getValue("severityText").jsonPrimitive.content)
        assertEquals(protoLog.dropped_attributes_count, jsonLog.getValue("droppedAttributesCount").jsonPrimitive.int)
        assertEquals(protoLog.flags, jsonLog.getValue("flags").jsonPrimitive.int)
        assertEquals(protoLog.event_name, jsonLog.getValue("eventName").jsonPrimitive.content)
    }
}
