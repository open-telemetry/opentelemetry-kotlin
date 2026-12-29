package io.opentelemetry.kotlin.metrics.ext

import io.opentelemetry.kotlin.aliases.OtelJavaExemplarFilter
import io.opentelemetry.kotlin.metrics.ExemplarFilter

internal fun ExemplarFilter.toOtelJavaExemplarFilter(): OtelJavaExemplarFilter = when (this) {
    ExemplarFilter.ALWAYS_ON -> OtelJavaExemplarFilter.alwaysOn()
    ExemplarFilter.ALWAYS_OFF -> OtelJavaExemplarFilter.alwaysOff()
    ExemplarFilter.TRACE_BASED -> OtelJavaExemplarFilter.traceBased()
}
