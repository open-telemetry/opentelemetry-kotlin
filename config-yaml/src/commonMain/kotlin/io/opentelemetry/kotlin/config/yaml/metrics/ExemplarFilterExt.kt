package io.opentelemetry.kotlin.config.yaml.metrics

import io.opentelemetry.kotlin.ExperimentalApi
import io.opentelemetry.kotlin.config.schema.model.ExemplarFilter
import io.opentelemetry.kotlin.metrics.ExemplarFilter as SdkExemplarFilter

@OptIn(ExperimentalApi::class)
internal fun ExemplarFilter.toSdkExemplarFilter(): SdkExemplarFilter = when (this) {
    ExemplarFilter.ALWAYS_ON -> SdkExemplarFilter.ALWAYS_ON
    ExemplarFilter.ALWAYS_OFF -> SdkExemplarFilter.ALWAYS_OFF
    ExemplarFilter.TRACE_BASED -> SdkExemplarFilter.TRACE_BASED
}
