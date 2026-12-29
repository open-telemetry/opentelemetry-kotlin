package io.opentelemetry.kotlin.metrics.data

import io.opentelemetry.kotlin.tracing.SpanContext

class FakeDoubleExemplarData(
    override val value: Double = 1.0,
    override val filteredAttributes: Map<String, Any> = emptyMap(),
    override val epochNanos: Long = 1000,
    override val spanContext: SpanContext = SpanContext.invalid,
) : DoubleExemplarData
