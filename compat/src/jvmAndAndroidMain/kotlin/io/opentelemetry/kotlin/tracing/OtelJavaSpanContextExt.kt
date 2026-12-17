package io.opentelemetry.kotlin.tracing

import io.opentelemetry.kotlin.ExperimentalApi
import io.opentelemetry.kotlin.aliases.OtelJavaSpanContext
import io.opentelemetry.kotlin.propagation.utils.W3CTraceStateValidator

private const val SAMPLED_BIT = 0b01
private const val RANDOM_BIT = 0b10

/**
 * Copies an opentelemetry-java span context into the Kotlin [SpanContext] implementation. Any
 * trace state entry that the Kotlin implementation rejects is dropped.
 */
@ExperimentalApi
public fun OtelJavaSpanContext.toOtelKotlinSpanContext(): SpanContext {
    val flags = traceFlags.asByte().toInt()
    return SpanContext.create(traceId, spanId) {
        isSampled = (flags and SAMPLED_BIT) != 0
        isRandom = (flags and RANDOM_BIT) != 0
        isRemote = this@toOtelKotlinSpanContext.isRemote
        traceState {
            // entries come from opentelemetry-java, not from API misuse, so drop invalid ones
            // here instead of letting put() report them
            this@toOtelKotlinSpanContext.traceState.forEach { key, value ->
                if (W3CTraceStateValidator.isValidKey(key) && W3CTraceStateValidator.isValidValue(value)) {
                    put(key, value)
                }
            }
        }
    }
}
