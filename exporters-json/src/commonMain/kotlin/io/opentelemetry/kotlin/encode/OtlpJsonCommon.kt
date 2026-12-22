package io.opentelemetry.kotlin.encode

import io.opentelemetry.kotlin.InstrumentationScopeInfo
import io.opentelemetry.kotlin.attributes.AnyValue
import io.opentelemetry.kotlin.resource.Resource
import io.opentelemetry.kotlin.tracing.TraceFlags
import io.opentelemetry.kotlin.tracing.TraceState
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi

internal fun Resource.toOtlpJson(): JsonObject = buildJsonObject {
    put("attributes", attributes.toOtlpJsonAttributes())
    put("droppedAttributesCount", 0)
}

internal fun InstrumentationScopeInfo.toOtlpJson(): JsonObject = buildJsonObject {
    put("name", name)
    version?.let { put("version", it) }
    put("attributes", attributes.toOtlpJsonAttributes())
    put("droppedAttributesCount", 0)
}

internal fun Map<String, Any>.toOtlpJsonAttributes(): JsonArray = buildJsonArray {
    forEach { (key, value) ->
        add(
            buildJsonObject {
                put("key", key)
                put("value", anyToOtlpJson(value))
            }
        )
    }
}

@OptIn(ExperimentalEncodingApi::class)
internal fun anyToOtlpJson(value: Any): JsonObject = buildJsonObject {
    when (value) {
        is AnyValue.StringValue -> put("stringValue", value.value)
        is AnyValue.BoolValue -> put("boolValue", value.value)
        is AnyValue.LongValue -> put("intValue", value.value.toString())
        is AnyValue.DoubleValue -> put("doubleValue", value.value)
        is AnyValue.ListValue -> put(
            "arrayValue",
            buildJsonObject {
                put(
                    "values",
                    buildJsonArray {
                        value.value.forEach { add(anyToOtlpJson(it)) }
                    }
                )
            }
        )
        is AnyValue.MapValue -> put(
            "kvlistValue",
            buildJsonObject {
                put(
                    "values",
                    buildJsonArray {
                        value.value.forEach { (k, v) ->
                            add(
                                buildJsonObject {
                                    put("key", k)
                                    put("value", anyToOtlpJson(v))
                                }
                            )
                        }
                    }
                )
            }
        )
        is AnyValue.BytesValue -> put("bytesValue", Base64.encode(value.value))
        is String -> put("stringValue", value)
        is Boolean -> put("boolValue", value)
        is Long -> put("intValue", value.toString())
        is Int -> put("intValue", value.toString())
        is Double -> put("doubleValue", value)
        is Float -> put("doubleValue", value.toDouble())
        is List<*> -> put(
            "arrayValue",
            buildJsonObject {
                put(
                    "values",
                    buildJsonArray {
                        value.filterNotNull().forEach { add(anyToOtlpJson(it)) }
                    }
                )
            }
        )
        is ByteArray -> put("bytesValue", Base64.encode(value))
        else -> put("stringValue", value.toString())
    }
}

internal fun TraceState.toW3CString(): String =
    asMap().entries.joinToString(",") { "${it.key}=${it.value}" }

internal fun TraceFlags.toFlagsInt(): Int =
    (if (isSampled) 0x01 else 0x00) or (if (isRandom) 0x02 else 0x00)
