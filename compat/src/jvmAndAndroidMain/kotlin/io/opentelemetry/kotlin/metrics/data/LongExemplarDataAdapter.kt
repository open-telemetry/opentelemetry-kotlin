package io.opentelemetry.kotlin.metrics.data

import io.opentelemetry.kotlin.aliases.OtelJavaLongExemplarData
import io.opentelemetry.kotlin.attributes.convertToMap
import io.opentelemetry.kotlin.tracing.toOtelKotlinSpanContext

internal class LongExemplarDataAdapter(impl: OtelJavaLongExemplarData) : LongExemplarData {
    override val value: Long = impl.value
    override val filteredAttributes: Map<String, Any> = impl.filteredAttributes.convertToMap()
    override val epochNanos: Long = impl.epochNanos
    override val spanContext = impl.spanContext.toOtelKotlinSpanContext()
}
