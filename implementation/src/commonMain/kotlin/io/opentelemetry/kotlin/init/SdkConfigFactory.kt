package io.opentelemetry.kotlin.init

import io.opentelemetry.kotlin.behavior.OpenTelemetryBehavior
import io.opentelemetry.kotlin.behavior.logging.LogRecordProcessorBehavior
import io.opentelemetry.kotlin.behavior.tracing.SamplerBehavior
import io.opentelemetry.kotlin.behavior.tracing.SpanProcessorBehavior
import io.opentelemetry.kotlin.error.SdkError
import io.opentelemetry.kotlin.error.SdkErrorSeverity
import io.opentelemetry.kotlin.error.reportError
import io.opentelemetry.kotlin.factory.IdGenerator
import io.opentelemetry.kotlin.factory.IdGeneratorImpl
import io.opentelemetry.kotlin.factory.ResourceFactory
import io.opentelemetry.kotlin.factory.ResourceFactoryImpl
import io.opentelemetry.kotlin.factory.guarded
import io.opentelemetry.kotlin.factory.toIdGenerator
import io.opentelemetry.kotlin.init.config.LoggingConfig
import io.opentelemetry.kotlin.init.config.MetricsConfig
import io.opentelemetry.kotlin.init.config.TracingConfig
import io.opentelemetry.kotlin.resource.SdkMode
import io.opentelemetry.kotlin.resource.detectResource
import io.opentelemetry.kotlin.resource.sdkDefaultResource

/**
 * [OpenTelemetryBehavior] should be preferred to using this class. This will be removed eventually.
 */
internal class SdkConfigFactory(
    private val cfg: OpenTelemetryConfigImpl,
    behavior: OpenTelemetryBehavior,
    resourceFactory: ResourceFactory = ResourceFactoryImpl(cfg.sdkErrorHandler),
) {

    val idGenerator: IdGenerator =
        (behavior.tracerProvider?.idGenerator?.toIdGenerator(cfg.sdkErrorHandler) ?: IdGeneratorImpl())
            .guarded(cfg.sdkErrorHandler)

    private val sampler: SamplerBehavior? = behavior.tracerProvider?.sampler

    private val spanProcessors: List<SpanProcessorBehavior> = behavior.tracerProvider?.processors ?: emptyList()

    private val logProcessors: List<LogRecordProcessorBehavior> = behavior.loggerProvider?.processors ?: emptyList()

    private val exemplarFilter = behavior.meterProvider?.exemplarFilter

    private val hasResolvedMetricReaders = !behavior.meterProvider?.readers.isNullOrEmpty()

    private val baseResource = resourceFactory.sdkDefaultResource(SdkMode.REGULAR)
        .merge(
            cfg.resourceDetectionConfig.detectors.detectResource(
                factory = resourceFactory,
                errorHandler = cfg.sdkErrorHandler,
                detectorNames = behavior.resource?.detection?.detectorNames,
                includedAttributes = behavior.resource?.detection?.includedAttributes,
                excludedAttributes = behavior.resource?.detection?.excludedAttributes,
            )
        )
        .merge(behavior.resource?.toResource() ?: resourceFactory.empty)

    fun generateTracingConfig(): TracingConfig {
        cfg.tracingConfig.applyResolvedSampler(sampler)
        return cfg.tracingConfig.generateTracingConfig(baseResource, spanProcessors)
    }

    fun generateLoggingConfig(): LoggingConfig =
        cfg.loggingConfig.generateLoggingConfig(baseResource, logProcessors)

    fun generateMetricsConfig(): MetricsConfig {
        if (hasResolvedMetricReaders) {
            reportUnsupportedMetricReaders()
        }
        return cfg.metricsConfig.generateMetricsConfig(baseResource, exemplarFilter)
    }

    // The SDK has no periodic or pull reader yet, so readers from environment variables or a config file
    // can't be built. Report them rather than dropping them without a message.
    private fun reportUnsupportedMetricReaders() {
        cfg.sdkErrorHandler.reportError(
            SdkError.ApiMisuse(
                api = "MetricReader",
                message = "The Kotlin SDK can't build metric readers from OTEL_METRICS_EXPORTER, the " +
                    "OTEL_METRIC_EXPORT_* variables or a config file yet, so they are ignored. " +
                    "Register a reader with meterProvider { metricReader { ... } } instead.",
                severity = SdkErrorSeverity.WARNING,
            )
        )
    }
}
