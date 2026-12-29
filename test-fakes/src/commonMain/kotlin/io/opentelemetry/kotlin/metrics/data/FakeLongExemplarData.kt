package io.opentelemetry.kotlin.metrics.data

import io.opentelemetry.kotlin.tracing.SpanContext

class FakeLongExemplarData(
    override val value: Long = 1,
    override val filteredAttributes: Map<String, Any> = emptyMap(),
    override val epochNanos: Long = 1000,
    override val spanContext: SpanContext = SpanContext.invalid,
) : LongExemplarData
