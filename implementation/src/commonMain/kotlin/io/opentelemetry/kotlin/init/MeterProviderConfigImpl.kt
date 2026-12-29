package io.opentelemetry.kotlin.init

import io.opentelemetry.kotlin.Clock
import io.opentelemetry.kotlin.config.dsl.ExportConfigDslImpl
import io.opentelemetry.kotlin.config.dsl.ResourceConfigDslImpl
import io.opentelemetry.kotlin.error.SdkError
import io.opentelemetry.kotlin.error.SdkErrorHandler
import io.opentelemetry.kotlin.error.SdkErrorSeverity
import io.opentelemetry.kotlin.error.guardOrDefault
import io.opentelemetry.kotlin.error.reportError
import io.opentelemetry.kotlin.init.config.MetricsConfig
import io.opentelemetry.kotlin.metrics.ExemplarFilter
import io.opentelemetry.kotlin.metrics.export.MetricReader
import io.opentelemetry.kotlin.metrics.view.View
import io.opentelemetry.kotlin.resource.Resource

internal class MeterProviderConfigImpl(
    private val clock: Clock,
    private val sdkErrorHandler: SdkErrorHandler,
    private val resourceConfig: ResourceConfigDslImpl = ResourceConfigDslImpl()
) : MeterProviderConfigDsl, ResourceConfigDsl by resourceConfig {

    private val readerFactories = mutableListOf<ExportConfigDsl.() -> MetricReader>()

    private var configuredExemplarFilter: ExemplarFilter? = null

    override var exemplarFilter: ExemplarFilter
        get() = configuredExemplarFilter ?: ExemplarFilter.TRACE_BASED
        set(value) {
            configuredExemplarFilter = value
        }

    private val views = mutableListOf<View>()

    override fun metricReader(action: ExportConfigDsl.() -> MetricReader) {
        readerFactories.add(action)
    }

    override fun view(action: ViewConfigDsl.() -> Unit) {
        sdkErrorHandler
            .guardOrDefault(null, details = "Failed to register a View") {
                ViewConfigImpl().apply(action).toView()
            }
            ?.let(views::add)
    }

    fun generateMetricsConfig(base: Resource, filter: ExemplarFilter? = null): MetricsConfig = MetricsConfig(
        resource = base.merge(resourceConfig.toBehavior().toResource()),
        sdkErrorHandler = sdkErrorHandler,
        readers = buildReaders(),
        exemplarFilter = configuredExemplarFilter ?: filter ?: ExemplarFilter.TRACE_BASED,
        views = views.toList(),
    )

    private fun buildReaders(): List<MetricReader> = buildList {
        val config = ExportConfigDslImpl(clock, sdkErrorHandler)
        // A factory can call back into the DSL. Only run factories configured before the build.
        for (factory in readerFactories.toList()) {
            val reader = sdkErrorHandler.guardOrDefault(null, "Failed to create a MetricReader") {
                config.factory()
            } ?: continue
            if (any { it === reader }) {
                sdkErrorHandler.reportError(
                    SdkError.ApiMisuse(
                        api = "MeterProviderConfigDsl.metricReader",
                        message = "Ignoring duplicate registration of the same MetricReader.",
                        severity = SdkErrorSeverity.WARNING,
                    )
                )
            } else {
                add(reader)
            }
        }
    }
}
