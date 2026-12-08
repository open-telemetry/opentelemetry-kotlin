package io.opentelemetry.kotlin.docs.snippets.propagation

import io.opentelemetry.kotlin.propagation.TextMapPropagator

// region propagation-built-ins
fun builtInPropagators() {
    val traceContext = TextMapPropagator.w3cTraceContext
    val baggage = TextMapPropagator.w3cBaggage
    val noop = TextMapPropagator.noop

    // fields() lists the headers each propagator reads and writes.
    println(traceContext.fields()) // [traceparent, tracestate]
    println(baggage.fields()) // [baggage]
    println(noop.fields()) // []
}
// end-region
