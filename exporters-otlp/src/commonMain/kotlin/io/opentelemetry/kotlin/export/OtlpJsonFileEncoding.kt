package io.opentelemetry.kotlin.export

import io.opentelemetry.kotlin.InstrumentationScopeInfo
import io.opentelemetry.kotlin.attributes.AnyValue
import io.opentelemetry.kotlin.attributes.AttributeValue
import io.opentelemetry.kotlin.attributes.toAttributeValues
import io.opentelemetry.kotlin.error.SdkErrorHandler
import io.opentelemetry.kotlin.error.guardOrDefault
import io.opentelemetry.kotlin.logging.data.LogRecordData
import io.opentelemetry.kotlin.logging.normalizeLogBody
import io.opentelemetry.kotlin.propagation.utils.isValidSpanIdBytes
import io.opentelemetry.kotlin.propagation.utils.isValidTraceIdBytes
import io.opentelemetry.kotlin.resource.Resource
import io.opentelemetry.kotlin.tracing.SpanContext
import io.opentelemetry.kotlin.tracing.SpanKind
import io.opentelemetry.kotlin.tracing.StatusCode
import io.opentelemetry.kotlin.tracing.StatusData
import io.opentelemetry.kotlin.tracing.data.SpanData
import io.opentelemetry.kotlin.tracing.data.SpanEventData
import io.opentelemetry.kotlin.tracing.data.SpanLinkData
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi

internal class OtlpJsonSpanEncoder(
    private val sdkErrorHandler: SdkErrorHandler,
) {
    fun encode(span: SpanData): String = buildJsonObject {
        putJsonArray("resourceSpans") {
            add(
                buildJsonObject {
                    put("resource", span.resource.toOtlpResource())
                    val resourceSchemaUrl = span.resource.schemaUrl
                    if (!resourceSchemaUrl.isNullOrEmpty()) {
                        put("schemaUrl", resourceSchemaUrl)
                    }
                    putJsonArray("scopeSpans") {
                        add(
                            buildJsonObject {
                                put("scope", span.instrumentationScopeInfo.toOtlpScope())
                                val scopeSchemaUrl = span.instrumentationScopeInfo.schemaUrl
                                if (!scopeSchemaUrl.isNullOrEmpty()) {
                                    put("schemaUrl", scopeSchemaUrl)
                                }
                                put("spans", JsonArray(listOf(span.toOtlpSpan(sdkErrorHandler))))
                            }
                        )
                    }
                }
            )
        }
    }.toString()
}

internal class OtlpJsonLogRecordEncoder(
    private val sdkErrorHandler: SdkErrorHandler,
) {
    fun encode(logRecord: LogRecordData): String = buildJsonObject {
        putJsonArray("resourceLogs") {
            add(
                buildJsonObject {
                    put("resource", logRecord.resource.toOtlpResource())
                    val resourceSchemaUrl = logRecord.resource.schemaUrl
                    if (!resourceSchemaUrl.isNullOrEmpty()) {
                        put("schemaUrl", resourceSchemaUrl)
                    }
                    putJsonArray("scopeLogs") {
                        add(
                            buildJsonObject {
                                put("scope", logRecord.instrumentationScopeInfo.toOtlpScope())
                                val scopeSchemaUrl = logRecord.instrumentationScopeInfo.schemaUrl
                                if (!scopeSchemaUrl.isNullOrEmpty()) {
                                    put("schemaUrl", scopeSchemaUrl)
                                }
                                put("logRecords", JsonArray(listOf(logRecord.toOtlpLogRecord(sdkErrorHandler))))
                            }
                        )
                    }
                }
            )
        }
    }.toString()
}

private fun SpanData.toOtlpSpan(sdkErrorHandler: SdkErrorHandler): JsonObject = buildJsonObject {
    put("traceId", spanContext.traceId)
    put("spanId", spanContext.spanId)
    val state = sdkErrorHandler.traceStateString(spanContext)
    if (state.isNotEmpty()) {
        put("traceState", state)
    }
    if (parent.isValid) {
        put("parentSpanId", parent.spanId)
    }
    val flags = spanContext.spanFlags(parent)
    if (flags != 0) {
        put("flags", flags)
    }
    if (name.isNotEmpty()) {
        put("name", name)
    }
    put("kind", spanKind.toOtlpKind())
    put("startTimeUnixNano", startTimestamp.toString())
    endTimestamp?.let { put("endTimeUnixNano", it.toString()) }
    val encodedAttributes = attributes.toOtlpAttributes()
    if (encodedAttributes.isNotEmpty()) {
        put("attributes", encodedAttributes)
    }
    if (droppedAttributesCount > 0) {
        put("droppedAttributesCount", droppedAttributesCount)
    }
    if (events.isNotEmpty()) {
        put("events", JsonArray(events.map { it.toOtlpEvent() }))
    }
    if (droppedEventsCount > 0) {
        put("droppedEventsCount", droppedEventsCount)
    }
    if (links.isNotEmpty()) {
        put("links", JsonArray(links.map { it.toOtlpLink(sdkErrorHandler) }))
    }
    if (droppedLinksCount > 0) {
        put("droppedLinksCount", droppedLinksCount)
    }
    if (status.statusCode != StatusCode.UNSET || !status.description.isNullOrEmpty()) {
        put("status", status.toOtlpStatus())
    }
    if (!spanType.isNullOrEmpty()) {
        put("type", spanType)
    }
}

private fun LogRecordData.toOtlpLogRecord(sdkErrorHandler: SdkErrorHandler): JsonObject = buildJsonObject {
    timestamp?.let { put("timeUnixNano", it.toString()) }
    observedTimestamp?.let { put("observedTimeUnixNano", it.toString()) }
    severityNumber?.let { put("severityNumber", it.value) }
    if (!severityText.isNullOrEmpty()) {
        put("severityText", severityText)
    }
    body.toOtlpBody(sdkErrorHandler)?.let { put("body", it) }
    val encodedAttributes = attributes.toOtlpAttributes()
    if (encodedAttributes.isNotEmpty()) {
        put("attributes", encodedAttributes)
    }
    if (droppedAttributesCount > 0) {
        put("droppedAttributesCount", droppedAttributesCount)
    }
    val flags = spanContext.traceFlagsInt()
    if (flags != 0) {
        put("flags", flags)
    }
    // A log record may be correlated with a trace without a span, so each ID is checked separately.
    if (spanContext.traceIdBytes.isValidTraceIdBytes()) {
        put("traceId", spanContext.traceId)
    }
    if (spanContext.spanIdBytes.isValidSpanIdBytes()) {
        put("spanId", spanContext.spanId)
    }
    if (!eventName.isNullOrEmpty()) {
        put("eventName", eventName)
    }
}

private fun SpanEventData.toOtlpEvent(): JsonObject = buildJsonObject {
    put("timeUnixNano", timestamp.toString())
    if (name.isNotEmpty()) {
        put("name", name)
    }
    val encodedAttributes = attributes.toOtlpAttributes()
    if (encodedAttributes.isNotEmpty()) {
        put("attributes", encodedAttributes)
    }
    if (droppedAttributesCount > 0) {
        put("droppedAttributesCount", droppedAttributesCount)
    }
}

private fun SpanLinkData.toOtlpLink(sdkErrorHandler: SdkErrorHandler): JsonObject = buildJsonObject {
    put("traceId", spanContext.traceId)
    put("spanId", spanContext.spanId)
    val state = sdkErrorHandler.traceStateString(spanContext)
    if (state.isNotEmpty()) {
        put("traceState", state)
    }
    val encodedAttributes = attributes.toOtlpAttributes()
    if (encodedAttributes.isNotEmpty()) {
        put("attributes", encodedAttributes)
    }
    if (droppedAttributesCount > 0) {
        put("droppedAttributesCount", droppedAttributesCount)
    }
    val flags = spanContext.linkFlags()
    if (flags != 0) {
        put("flags", flags)
    }
}

private fun StatusData.toOtlpStatus(): JsonObject = buildJsonObject {
    if (!description.isNullOrEmpty()) {
        put("message", description)
    }
    val code = when (statusCode) {
        StatusCode.UNSET -> 0
        StatusCode.OK -> 1
        StatusCode.ERROR -> 2
    }
    if (code != 0) {
        put("code", code)
    }
}

private fun Resource.toOtlpResource(): JsonObject = buildJsonObject {
    val encodedAttributes = attributes.toOtlpAttributes()
    if (encodedAttributes.isNotEmpty()) {
        put("attributes", encodedAttributes)
    }
}

private fun InstrumentationScopeInfo.toOtlpScope(): JsonObject = buildJsonObject {
    if (name.isNotEmpty()) {
        put("name", name)
    }
    if (!version.isNullOrEmpty()) {
        put("version", version)
    }
    val encodedAttributes = attributes.toOtlpAttributes()
    if (encodedAttributes.isNotEmpty()) {
        put("attributes", encodedAttributes)
    }
    if (droppedAttributesCount > 0) {
        put("droppedAttributesCount", droppedAttributesCount)
    }
}

private fun Map<String, Any>.toOtlpAttributes(): JsonArray = buildJsonArray {
    toAttributeValues().forEach { (key, value) ->
        add(
            buildJsonObject {
                put("key", key)
                put("value", value.toOtlpAnyValue())
            }
        )
    }
}

private fun AttributeValue.toOtlpAnyValue(): JsonObject = when (this) {
    is AttributeValue.Str -> AnyValue.StringValue(value).toOtlpJson()
    is AttributeValue.Bool -> AnyValue.BoolValue(value).toOtlpJson()
    is AttributeValue.Long -> AnyValue.LongValue(value).toOtlpJson()
    is AttributeValue.Double -> AnyValue.DoubleValue(value).toOtlpJson()
    is AttributeValue.StrList -> listAnyValue(value.map { AnyValue.StringValue(it) })
    is AttributeValue.BoolList -> listAnyValue(value.map { AnyValue.BoolValue(it) })
    is AttributeValue.LongList -> listAnyValue(value.map { AnyValue.LongValue(it) })
    is AttributeValue.DoubleList -> listAnyValue(value.map { AnyValue.DoubleValue(it) })
    is AttributeValue.Value -> value.toOtlpJson()
}

private fun AnyValue.toOtlpJson(): JsonObject = when (this) {
    AnyValue.NullValue -> JsonObject(emptyMap())
    is AnyValue.StringValue -> buildJsonObject { put("stringValue", value) }
    is AnyValue.BoolValue -> buildJsonObject { put("boolValue", value) }
    is AnyValue.LongValue -> buildJsonObject { put("intValue", value.toString()) }
    is AnyValue.DoubleValue -> buildJsonObject { put("doubleValue", doubleJson(value)) }
    is AnyValue.BytesValue -> buildJsonObject { put("bytesValue", value.toBase64()) }
    is AnyValue.ListValue -> listAnyValue(value)
    is AnyValue.MapValue -> buildJsonObject {
        putJsonObject("kvlistValue") {
            put(
                "values",
                JsonArray(
                    value.map { (key, entry) ->
                        buildJsonObject {
                            put("key", key)
                            put("value", entry.toOtlpJson())
                        }
                    }
                )
            )
        }
    }
}

private fun listAnyValue(values: List<AnyValue>): JsonObject = buildJsonObject {
    putJsonObject("arrayValue") {
        put("values", JsonArray(values.map { it.toOtlpJson() }))
    }
}

private fun Any?.toOtlpBody(sdkErrorHandler: SdkErrorHandler): JsonObject? =
    sdkErrorHandler.guardOrDefault(null, "Failed to encode log body") {
        val normalized = normalizeLogBody(this) ?: return@guardOrDefault null
        val anyValue = when (normalized) {
            is AnyValue -> normalized
            is String -> AnyValue.StringValue(normalized)
            is Boolean -> AnyValue.BoolValue(normalized)
            is Long -> AnyValue.LongValue(normalized)
            is Double -> AnyValue.DoubleValue(normalized)
            else -> AnyValue.StringValue(normalized.toString())
        }
        anyValue.toOtlpJson()
    }

@OptIn(ExperimentalEncodingApi::class)
private fun ByteArray.toBase64(): String = Base64.encode(this)

private fun doubleJson(value: Double): JsonElement =
    if (value.isFinite()) JsonPrimitive(value) else JsonPrimitive(value.toString())

private fun SdkErrorHandler.traceStateString(context: SpanContext): String =
    guardOrDefault("", "Failed to read trace state") {
        context.traceState.asMap().entries.joinToString(",") { (key, value) -> "$key=$value" }
    }

private fun SpanKind.toOtlpKind(): Int = when (this) {
    SpanKind.INTERNAL -> 1
    SpanKind.SERVER -> 2
    SpanKind.CLIENT -> 3
    SpanKind.PRODUCER -> 4
    SpanKind.CONSUMER -> 5
}

private const val SAMPLED_FLAG = 0x1
private const val RANDOM_FLAG = 0x2
private const val CONTEXT_HAS_IS_REMOTE_FLAG = 0x100
private const val CONTEXT_IS_REMOTE_FLAG = 0x200

private fun SpanContext.traceFlagsInt(): Int {
    var flags = 0
    if (traceFlags.isSampled) {
        flags = flags or SAMPLED_FLAG
    }
    if (traceFlags.isRandom) {
        flags = flags or RANDOM_FLAG
    }
    return flags
}

private fun SpanContext.spanFlags(parent: SpanContext): Int {
    var flags = traceFlagsInt()
    if (parent.isValid) {
        flags = flags or CONTEXT_HAS_IS_REMOTE_FLAG
        if (parent.isRemote) {
            flags = flags or CONTEXT_IS_REMOTE_FLAG
        }
    }
    return flags
}

private fun SpanContext.linkFlags(): Int {
    var flags = traceFlagsInt()
    if (isValid) {
        flags = flags or CONTEXT_HAS_IS_REMOTE_FLAG
        if (isRemote) {
            flags = flags or CONTEXT_IS_REMOTE_FLAG
        }
    }
    return flags
}
