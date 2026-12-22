package io.opentelemetry.kotlin.tracing.encode

import io.opentelemetry.kotlin.encode.toOtlpJson
import io.opentelemetry.kotlin.encode.toOtlpJsonAttributes
import io.opentelemetry.kotlin.encode.toSpanFlagsInt
import io.opentelemetry.kotlin.encode.toW3CString
import io.opentelemetry.kotlin.tracing.SpanKind
import io.opentelemetry.kotlin.tracing.StatusCode
import io.opentelemetry.kotlin.tracing.data.SpanData
import io.opentelemetry.kotlin.tracing.data.SpanEventData
import io.opentelemetry.kotlin.tracing.data.SpanLinkData
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

class JsonSpanEncoder {
    fun encode(telemetry: List<SpanData>): String {
        val tracesData = buildJsonObject {
            put(
                "resourceSpans",
                buildJsonArray {
                    telemetry.groupBy { it.resource }.forEach { (resource, spansForResource) ->
                        add(
                            buildJsonObject {
                                put("resource", resource.toOtlpJson())
                                put(
                                    "scopeSpans",
                                    buildJsonArray {
                                        spansForResource
                                            .groupBy { it.instrumentationScopeInfo }
                                            .forEach { (scope, spans) ->
                                                add(
                                                    buildJsonObject {
                                                        put("scope", scope.toOtlpJson())
                                                        put(
                                                            "spans",
                                                            buildJsonArray {
                                                                spans.forEach { add(it.toOtlpJson()) }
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
        return Json.encodeToString(JsonObject.serializer(), tracesData)
    }
}

private fun SpanData.toOtlpJson(): JsonObject = buildJsonObject {
    put("traceId", spanContext.traceId)
    put("spanId", spanContext.spanId)
    put("traceState", spanContext.traceState.toW3CString())
    put(
        "parentSpanId",
        if (parent.isValid) {
            parent.spanId
        } else {
            ""
        }
    )
    put("flags", spanContext.toSpanFlagsInt(remoteContext = parent))
    put("name", name)
    put("kind", spanKind.toProtoNumber())
    put("type", spanType.orEmpty())
    put("startTimeUnixNano", startTimestamp.toString())
    put("endTimeUnixNano", (endTimestamp ?: 0L).toString())
    put("attributes", attributes.toOtlpJsonAttributes())
    put("droppedAttributesCount", droppedAttributesCount)
    put(
        "events",
        buildJsonArray {
            events.forEach { add(it.toOtlpJson()) }
        }
    )
    put("droppedEventsCount", droppedEventsCount)
    put(
        "links",
        buildJsonArray {
            links.forEach { add(it.toOtlpJson()) }
        }
    )
    put("droppedLinksCount", droppedLinksCount)
    put(
        "status",
        buildJsonObject {
            put("message", status.description ?: "")
            put("code", status.statusCode.toProtoNumber())
        }
    )
}

private fun SpanEventData.toOtlpJson(): JsonObject = buildJsonObject {
    put("timeUnixNano", timestamp.toString())
    put("name", name)
    put("attributes", attributes.toOtlpJsonAttributes())
    put("droppedAttributesCount", droppedAttributesCount)
}

private fun SpanLinkData.toOtlpJson(): JsonObject = buildJsonObject {
    put("traceId", spanContext.traceId)
    put("spanId", spanContext.spanId)
    put("traceState", spanContext.traceState.toW3CString())
    put("flags", spanContext.toSpanFlagsInt(remoteContext = spanContext))
    put("attributes", attributes.toOtlpJsonAttributes())
    put("droppedAttributesCount", droppedAttributesCount)
}

private fun SpanKind.toProtoNumber(): Int = when (this) {
    SpanKind.INTERNAL -> 1
    SpanKind.SERVER -> 2
    SpanKind.CLIENT -> 3
    SpanKind.PRODUCER -> 4
    SpanKind.CONSUMER -> 5
}

private fun StatusCode.toProtoNumber(): Int = when (this) {
    StatusCode.UNSET -> 0
    StatusCode.OK -> 1
    StatusCode.ERROR -> 2
}
