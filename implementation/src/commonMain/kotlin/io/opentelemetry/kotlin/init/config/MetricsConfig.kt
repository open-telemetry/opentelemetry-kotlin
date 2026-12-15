package io.opentelemetry.kotlin.init.config

import io.opentelemetry.kotlin.ThreadSafe
import io.opentelemetry.kotlin.error.SdkErrorHandler
import io.opentelemetry.kotlin.metrics.ExemplarFilter
import io.opentelemetry.kotlin.metrics.export.MetricReader
import io.opentelemetry.kotlin.metrics.view.ViewRegistry
import io.opentelemetry.kotlin.resource.Resource

/**
 * Configuration for the Metrics API.
 */
@ThreadSafe
internal class MetricsConfig(

    /**
     * A resource to append to metrics.
     */
    val resource: Resource,

    /**
     * Handler used to report errors and misuse of the SDK.
     */
    val sdkErrorHandler: SdkErrorHandler,

    /** Readers in DSL registration order. */
    val readers: List<MetricReader> = emptyList(),

    /** Which measurements are eligible for exemplar sampling. */
    val exemplarFilter: ExemplarFilter = ExemplarFilter.TRACE_BASED,

    /** Views registered for the provider in declaration order. */
    val viewRegistry: ViewRegistry = ViewRegistry(emptyList()),
)
