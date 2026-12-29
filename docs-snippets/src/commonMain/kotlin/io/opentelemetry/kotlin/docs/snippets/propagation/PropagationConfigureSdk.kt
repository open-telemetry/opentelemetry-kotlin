package io.opentelemetry.kotlin.docs.snippets.propagation

import io.opentelemetry.kotlin.OpenTelemetry
import io.opentelemetry.kotlin.createOpenTelemetry
import io.opentelemetry.kotlin.propagation.TextMapPropagator

// region propagation-configure-sdk
fun createSdkWithPropagators(): OpenTelemetry = createOpenTelemetry {
    propagator {
        TextMapPropagator.composite(
            TextMapPropagator.w3cTraceContext, // traceparent + tracestate headers
            TextMapPropagator.w3cBaggage, // baggage header
        )
    }
}
// end-region
