@file:Suppress("DEPRECATION", "TYPEALIAS_EXPANSION_DEPRECATION")

package io.opentelemetry.kotlin.logging.export

import io.opentelemetry.kotlin.aliases.OtelJavaLogRecordData
import io.opentelemetry.kotlin.aliases.OtelJavaSeverity
import io.opentelemetry.kotlin.aliases.OtelJavaValue
import io.opentelemetry.kotlin.aliases.OtelJavaValueType
import io.opentelemetry.kotlin.attributes.attrsFromMap
import io.opentelemetry.kotlin.attributes.resourceFromMap
import io.opentelemetry.kotlin.attributes.toOtelJavaValue
import io.opentelemetry.kotlin.error.ErrorRateLimiter
import io.opentelemetry.kotlin.error.ProcessSdkErrorHandler
import io.opentelemetry.kotlin.error.reportUserCodeError
import io.opentelemetry.kotlin.logging.OtelJavaLogRecordDataImpl
import io.opentelemetry.kotlin.logging.data.LogRecordData
import io.opentelemetry.kotlin.logging.data.LogRecordDataAdapter
import io.opentelemetry.kotlin.logging.toOtelJavaSeverityNumber
import io.opentelemetry.kotlin.scope.toOtelJavaInstrumentationScopeInfo
import io.opentelemetry.kotlin.tracing.toOtelJavaSpanContext

internal fun LogRecordData.toOtelJavaLogRecordData(
    errorRateLimiter: ErrorRateLimiter = otelJavaBodyConversionLimiter,
): OtelJavaLogRecordData = when (this) {
    is LogRecordDataAdapter -> impl
    is ReadWriteLogRecordAdapter -> impl.toLogRecordData()
    else -> convertToOtelJavaLogRecordData(errorRateLimiter)
}

private fun LogRecordData.convertToOtelJavaLogRecordData(
    errorRateLimiter: ErrorRateLimiter,
): OtelJavaLogRecordData {
    return OtelJavaLogRecordDataImpl(
        timestampNanos = timestamp ?: 0,
        observedTimestampNanos = observedTimestamp ?: 0,
        spanContextImpl = spanContext.toOtelJavaSpanContext(),
        severityTextImpl = severityText,
        severityImpl = severityNumber?.toOtelJavaSeverityNumber()
            ?: OtelJavaSeverity.UNDEFINED_SEVERITY_NUMBER,
        bodyValueImpl = body.toOtelJavaBodyValue(errorRateLimiter),
        attributesImpl = attrsFromMap(attributes),
        totalAttributeCountImpl = attributes.size + droppedAttributesCount,
        eventNameImpl = eventName,
        resourceImpl = resourceFromMap(resource),
        scopeImpl = instrumentationScopeInfo.toOtelJavaInstrumentationScopeInfo()
    )
}

internal fun Any?.toOtelJavaBodyValue(
    errorRateLimiter: ErrorRateLimiter = otelJavaBodyConversionLimiter,
): OtelJavaValue<*>? = try {
    this?.toOtelJavaValue()?.takeIf { it.type != OtelJavaValueType.EMPTY }
} catch (exc: Throwable) {
    ProcessSdkErrorHandler.reportUserCodeError(exc, LOG_BODY_CONVERSION_ERROR, errorRateLimiter)
    null
}

private const val LOG_BODY_CONVERSION_ERROR = "LogRecordData.toOtelJavaBodyValue failed"
private val otelJavaBodyConversionLimiter = ErrorRateLimiter()
