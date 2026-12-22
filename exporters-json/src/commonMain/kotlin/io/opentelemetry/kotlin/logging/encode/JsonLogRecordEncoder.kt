package io.opentelemetry.kotlin.logging.encode

import io.opentelemetry.kotlin.encode.anyToOtlpJson
import io.opentelemetry.kotlin.encode.toFlagsInt
import io.opentelemetry.kotlin.encode.toOtlpJson
import io.opentelemetry.kotlin.encode.toOtlpJsonAttributes
import io.opentelemetry.kotlin.logging.data.LogRecordData
import io.opentelemetry.kotlin.logging.normalizeLogBody
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

class JsonLogRecordEncoder {
    fun encode(telemetry: List<LogRecordData>): String {
        val logsData = buildJsonObject {
            put(
                "resourceLogs",
                buildJsonArray {
                    telemetry.groupBy { it.resource }.forEach { (resource, logsForResource) ->
                        add(
                            buildJsonObject {
                                put("resource", resource.toOtlpJson())
                                put(
                                    "scopeLogs",
                                    buildJsonArray {
                                        logsForResource
                                            .groupBy { it.instrumentationScopeInfo }
                                            .forEach { (scope, logs) ->
                                                add(
                                                    buildJsonObject {
                                                        put("scope", scope.toOtlpJson())
                                                        put(
                                                            "logRecords",
                                                            buildJsonArray {
                                                                logs.forEach { add(it.toOtlpJson()) }
                                                            }
                                                        )
                                                        put("schemaUrl", scope.schemaUrl ?: "")
                                                    }
                                                )
                                            }
                                    }
                                )
                                put("schemaUrl", resource.schemaUrl ?: "")
                            }
                        )
                    }
                }
            )
        }
        return Json.encodeToString(JsonObject.serializer(), logsData)
    }
}

private fun LogRecordData.toOtlpJson(): JsonObject = buildJsonObject {
    put("timeUnixNano", (timestamp ?: 0L).toString())
    put("observedTimeUnixNano", (observedTimestamp ?: 0L).toString())
    put("severityNumber", severityNumber?.value ?: 0)
    put("severityText", severityText ?: "")
    normalizeLogBody(body)?.let { put("body", anyToOtlpJson(it)) }
    put("attributes", attributes.toOtlpJsonAttributes())
    put("droppedAttributesCount", droppedAttributesCount)
    put("flags", spanContext.traceFlags.toFlagsInt())
    put(
        "traceId",
        if (spanContext.traceIdBytes.any { it != 0.toByte() }) {
            spanContext.traceId
        } else {
            ""
        }
    )
    put(
        "spanId",
        if (spanContext.spanIdBytes.any { it != 0.toByte() }) {
            spanContext.spanId
        } else {
            ""
        }
    )
    put("eventName", eventName ?: "")
}
