package io.opentelemetry.kotlin.logging.export

import io.opentelemetry.kotlin.InstrumentationScopeInfo
import io.opentelemetry.kotlin.attributes.AnyValue as KotlinAnyValue
import io.opentelemetry.kotlin.error.ErrorRateLimiter
import io.opentelemetry.kotlin.error.ProcessSdkErrorHandler
import io.opentelemetry.kotlin.error.reportUserCodeError
import io.opentelemetry.kotlin.export.conversion.createKeyValues
import io.opentelemetry.kotlin.export.conversion.deserializedSpanContext
import io.opentelemetry.kotlin.export.conversion.toAttributeMap
import io.opentelemetry.kotlin.export.conversion.toFlagsInt
import io.opentelemetry.kotlin.export.conversion.toIdByteString
import io.opentelemetry.kotlin.export.conversion.toMapValue
import io.opentelemetry.kotlin.export.conversion.toNestedAnyValue
import io.opentelemetry.kotlin.export.conversion.toProtoAnyValue
import io.opentelemetry.kotlin.logging.data.LogRecordData
import io.opentelemetry.kotlin.logging.SeverityNumber
import io.opentelemetry.kotlin.logging.normalizeLogBody
import io.opentelemetry.kotlin.resource.Resource
import io.opentelemetry.kotlin.tracing.SpanContext
import io.opentelemetry.kotlin.proto.common.v1.AnyValue
import io.opentelemetry.kotlin.proto.logs.v1.LogRecord
import io.opentelemetry.kotlin.proto.logs.v1.SeverityNumber.SEVERITY_NUMBER_DEBUG
import io.opentelemetry.kotlin.proto.logs.v1.SeverityNumber.SEVERITY_NUMBER_DEBUG2
import io.opentelemetry.kotlin.proto.logs.v1.SeverityNumber.SEVERITY_NUMBER_DEBUG3
import io.opentelemetry.kotlin.proto.logs.v1.SeverityNumber.SEVERITY_NUMBER_DEBUG4
import io.opentelemetry.kotlin.proto.logs.v1.SeverityNumber.SEVERITY_NUMBER_ERROR
import io.opentelemetry.kotlin.proto.logs.v1.SeverityNumber.SEVERITY_NUMBER_ERROR2
import io.opentelemetry.kotlin.proto.logs.v1.SeverityNumber.SEVERITY_NUMBER_ERROR3
import io.opentelemetry.kotlin.proto.logs.v1.SeverityNumber.SEVERITY_NUMBER_ERROR4
import io.opentelemetry.kotlin.proto.logs.v1.SeverityNumber.SEVERITY_NUMBER_FATAL
import io.opentelemetry.kotlin.proto.logs.v1.SeverityNumber.SEVERITY_NUMBER_FATAL2
import io.opentelemetry.kotlin.proto.logs.v1.SeverityNumber.SEVERITY_NUMBER_FATAL3
import io.opentelemetry.kotlin.proto.logs.v1.SeverityNumber.SEVERITY_NUMBER_FATAL4
import io.opentelemetry.kotlin.proto.logs.v1.SeverityNumber.SEVERITY_NUMBER_INFO
import io.opentelemetry.kotlin.proto.logs.v1.SeverityNumber.SEVERITY_NUMBER_INFO2
import io.opentelemetry.kotlin.proto.logs.v1.SeverityNumber.SEVERITY_NUMBER_INFO3
import io.opentelemetry.kotlin.proto.logs.v1.SeverityNumber.SEVERITY_NUMBER_INFO4
import io.opentelemetry.kotlin.proto.logs.v1.SeverityNumber.SEVERITY_NUMBER_TRACE
import io.opentelemetry.kotlin.proto.logs.v1.SeverityNumber.SEVERITY_NUMBER_TRACE2
import io.opentelemetry.kotlin.proto.logs.v1.SeverityNumber.SEVERITY_NUMBER_TRACE3
import io.opentelemetry.kotlin.proto.logs.v1.SeverityNumber.SEVERITY_NUMBER_TRACE4
import io.opentelemetry.kotlin.proto.logs.v1.SeverityNumber.SEVERITY_NUMBER_UNSPECIFIED
import io.opentelemetry.kotlin.proto.logs.v1.SeverityNumber.SEVERITY_NUMBER_WARN
import io.opentelemetry.kotlin.proto.logs.v1.SeverityNumber.SEVERITY_NUMBER_WARN2
import io.opentelemetry.kotlin.proto.logs.v1.SeverityNumber.SEVERITY_NUMBER_WARN3
import io.opentelemetry.kotlin.proto.logs.v1.SeverityNumber.SEVERITY_NUMBER_WARN4


internal fun LogRecordData.toProtobuf(
    errorRateLimiter: ErrorRateLimiter = protoBodyConversionLimiter,
): LogRecord = LogRecord(
    trace_id = spanContext.traceIdBytes.toIdByteString(),
    span_id = spanContext.spanIdBytes.toIdByteString(),
    flags = spanContext.traceFlags.toFlagsInt(),
    time_unix_nano = timestamp ?: 0L,
    observed_time_unix_nano = observedTimestamp ?: 0L,
    severity_number = severityNumber?.convertSeverityNumber() ?: SEVERITY_NUMBER_UNSPECIFIED,
    severity_text = severityText ?: "",
    body = body.toProtoBody(errorRateLimiter),
    attributes = attributes.createKeyValues(),
    event_name = eventName ?: "",
    dropped_attributes_count = droppedAttributesCount,
)

internal fun LogRecord.toLogRecordData(
    resource: Resource,
    instrumentationScopeInfo: InstrumentationScopeInfo
): LogRecordData = DeserializedLogRecordData(
    timestamp = time_unix_nano,
    observedTimestamp = observed_time_unix_nano,
    severityNumber = severity_number.toSeverityNumber(),
    severityText = severity_text.ifEmpty { null },
    body = body?.toAny(),
    eventName = event_name.ifEmpty { null },
    attributes = attributes.toAttributeMap(),
    spanContext = deserializedSpanContext(
        traceIdBytes = trace_id.toByteArray(),
        spanIdBytes = span_id.toByteArray(),
        flags = flags,
    ),
    resource = resource,
    instrumentationScopeInfo = instrumentationScopeInfo,
    droppedAttributesCount = dropped_attributes_count
)

private fun Any?.toProtoBody(
    errorRateLimiter: ErrorRateLimiter,
): AnyValue? = try {
    when (val body = normalizeLogBody(this)) {
        null -> null
        is KotlinAnyValue -> body.toProtoAnyValue()
        is String -> AnyValue(string_value = body)
        is Boolean -> AnyValue(bool_value = body)
        is Long -> AnyValue(int_value = body)
        is Double -> AnyValue(double_value = body)
        else -> AnyValue(string_value = body.toString())
    }
} catch (exc: Throwable) {
    ProcessSdkErrorHandler.reportUserCodeError(exc, LOG_BODY_CONVERSION_ERROR, errorRateLimiter)
    null
}

private fun AnyValue.toAny(): Any? = when {
    string_value != null -> string_value
    bool_value   != null -> bool_value
    int_value    != null -> int_value
    double_value != null -> double_value
    bytes_value  != null -> KotlinAnyValue.BytesValue(bytes_value.toByteArray())
    array_value  != null -> KotlinAnyValue.ListValue(
        value = array_value.values.map { it.toNestedAnyValue() }
    )
    kvlist_value != null -> kvlist_value.toMapValue()
    else                 -> null
}

private fun SeverityNumber.convertSeverityNumber(): io.opentelemetry.kotlin.proto.logs.v1.SeverityNumber =
    when (this) {
        SeverityNumber.UNKNOWN -> SEVERITY_NUMBER_UNSPECIFIED
        SeverityNumber.TRACE -> SEVERITY_NUMBER_TRACE
        SeverityNumber.TRACE2 -> SEVERITY_NUMBER_TRACE2
        SeverityNumber.TRACE3 -> SEVERITY_NUMBER_TRACE3
        SeverityNumber.TRACE4 -> SEVERITY_NUMBER_TRACE4
        SeverityNumber.DEBUG -> SEVERITY_NUMBER_DEBUG
        SeverityNumber.DEBUG2 -> SEVERITY_NUMBER_DEBUG2
        SeverityNumber.DEBUG3 -> SEVERITY_NUMBER_DEBUG3
        SeverityNumber.DEBUG4 -> SEVERITY_NUMBER_DEBUG4
        SeverityNumber.INFO -> SEVERITY_NUMBER_INFO
        SeverityNumber.INFO2 -> SEVERITY_NUMBER_INFO2
        SeverityNumber.INFO3 -> SEVERITY_NUMBER_INFO3
        SeverityNumber.INFO4 -> SEVERITY_NUMBER_INFO4
        SeverityNumber.WARN -> SEVERITY_NUMBER_WARN
        SeverityNumber.WARN2 -> SEVERITY_NUMBER_WARN2
        SeverityNumber.WARN3 -> SEVERITY_NUMBER_WARN3
        SeverityNumber.WARN4 -> SEVERITY_NUMBER_WARN4
        SeverityNumber.ERROR -> SEVERITY_NUMBER_ERROR
        SeverityNumber.ERROR2 -> SEVERITY_NUMBER_ERROR2
        SeverityNumber.ERROR3 -> SEVERITY_NUMBER_ERROR3
        SeverityNumber.ERROR4 -> SEVERITY_NUMBER_ERROR4
        SeverityNumber.FATAL -> SEVERITY_NUMBER_FATAL
        SeverityNumber.FATAL2 -> SEVERITY_NUMBER_FATAL2
        SeverityNumber.FATAL3 -> SEVERITY_NUMBER_FATAL3
        SeverityNumber.FATAL4 -> SEVERITY_NUMBER_FATAL4
    }

private fun io.opentelemetry.kotlin.proto.logs.v1.SeverityNumber.toSeverityNumber(): SeverityNumber? =
    when (this) {
        SEVERITY_NUMBER_UNSPECIFIED -> null
        SEVERITY_NUMBER_TRACE -> SeverityNumber.TRACE
        SEVERITY_NUMBER_TRACE2 -> SeverityNumber.TRACE2
        SEVERITY_NUMBER_TRACE3 -> SeverityNumber.TRACE3
        SEVERITY_NUMBER_TRACE4 -> SeverityNumber.TRACE4
        SEVERITY_NUMBER_DEBUG -> SeverityNumber.DEBUG
        SEVERITY_NUMBER_DEBUG2 -> SeverityNumber.DEBUG2
        SEVERITY_NUMBER_DEBUG3 -> SeverityNumber.DEBUG3
        SEVERITY_NUMBER_DEBUG4 -> SeverityNumber.DEBUG4
        SEVERITY_NUMBER_INFO -> SeverityNumber.INFO
        SEVERITY_NUMBER_INFO2 -> SeverityNumber.INFO2
        SEVERITY_NUMBER_INFO3 -> SeverityNumber.INFO3
        SEVERITY_NUMBER_INFO4 -> SeverityNumber.INFO4
        SEVERITY_NUMBER_WARN -> SeverityNumber.WARN
        SEVERITY_NUMBER_WARN2 -> SeverityNumber.WARN2
        SEVERITY_NUMBER_WARN3 -> SeverityNumber.WARN3
        SEVERITY_NUMBER_WARN4 -> SeverityNumber.WARN4
        SEVERITY_NUMBER_ERROR -> SeverityNumber.ERROR
        SEVERITY_NUMBER_ERROR2 -> SeverityNumber.ERROR2
        SEVERITY_NUMBER_ERROR3 -> SeverityNumber.ERROR3
        SEVERITY_NUMBER_ERROR4 -> SeverityNumber.ERROR4
        SEVERITY_NUMBER_FATAL -> SeverityNumber.FATAL
        SEVERITY_NUMBER_FATAL2 -> SeverityNumber.FATAL2
        SEVERITY_NUMBER_FATAL3 -> SeverityNumber.FATAL3
        SEVERITY_NUMBER_FATAL4 -> SeverityNumber.FATAL4
    }

private class DeserializedLogRecordData(
    override val timestamp: Long?,
    override val observedTimestamp: Long?,
    override val severityNumber: SeverityNumber?,
    override val severityText: String?,
    override val body: Any?,
    override val eventName: String?,
    override val attributes: Map<String, Any>,
    override val spanContext: SpanContext,
    override val resource: Resource,
    override val instrumentationScopeInfo: InstrumentationScopeInfo,
    override val droppedAttributesCount: Int
) : LogRecordData

private const val LOG_BODY_CONVERSION_ERROR = "LogRecordData.toProtoBody failed"
private val protoBodyConversionLimiter = ErrorRateLimiter()
