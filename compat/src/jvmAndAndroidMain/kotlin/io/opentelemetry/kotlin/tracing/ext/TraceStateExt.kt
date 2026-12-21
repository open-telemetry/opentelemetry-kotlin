package io.opentelemetry.kotlin.tracing.ext

import io.opentelemetry.kotlin.aliases.OtelJavaTraceState
import io.opentelemetry.kotlin.error.ErrorRateLimiter
import io.opentelemetry.kotlin.error.ProcessSdkErrorHandler
import io.opentelemetry.kotlin.error.reportUserCodeError
import io.opentelemetry.kotlin.tracing.SpanContext
import io.opentelemetry.kotlin.tracing.TraceState

internal fun TraceState.toOtelJavaTraceState(
    errorRateLimiter: ErrorRateLimiter = otelJavaTraceStateConversionLimiter,
): OtelJavaTraceState = try {
    OtelJavaTraceState.builder().apply {
        asMap().entries.reversed().forEach { // reverse to preserve original order
            put(it.key, it.value)
        }
    }.build()
} catch (exc: Throwable) {
    ProcessSdkErrorHandler.reportUserCodeError(exc, TRACE_STATE_CONVERSION_ERROR, errorRateLimiter)
    OtelJavaTraceState.getDefault()
}

/**
 * Copies an opentelemetry-java trace state into the Kotlin [TraceState] implementation, preserving
 * entry order. Any entry that the Kotlin implementation rejects is dropped.
 */
internal fun OtelJavaTraceState.toOtelKotlinTraceState(): TraceState {
    val entries = mutableListOf<Pair<String, String>>()
    forEach { key, value -> entries.add(key to value) }

    // reverse to preserve original order
    return entries.asReversed().fold(SpanContext.invalid.traceState) { state, (key, value) ->
        state.put(key, value)
    }
}

private const val TRACE_STATE_CONVERSION_ERROR = "TraceState.toOtelJavaTraceState failed"
private val otelJavaTraceStateConversionLimiter = ErrorRateLimiter()
