package io.opentelemetry.kotlin.metrics.data

import io.opentelemetry.kotlin.aliases.OtelJavaDoubleExemplarData
import io.opentelemetry.kotlin.attributes.convertToMap
import io.opentelemetry.kotlin.tracing.toOtelKotlinSpanContext

internal class DoubleExemplarDataAdapter(impl: OtelJavaDoubleExemplarData) : DoubleExemplarData {
    override val value: Double = impl.value
    override val filteredAttributes: Map<String, Any> = impl.filteredAttributes.convertToMap()
    override val epochNanos: Long = impl.epochNanos
    override val spanContext = impl.spanContext.toOtelKotlinSpanContext()
}
