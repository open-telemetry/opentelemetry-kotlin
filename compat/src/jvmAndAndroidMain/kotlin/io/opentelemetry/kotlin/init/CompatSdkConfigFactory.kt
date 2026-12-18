package io.opentelemetry.kotlin.init

import io.opentelemetry.kotlin.Clock
import io.opentelemetry.kotlin.ExperimentalApi
import io.opentelemetry.kotlin.attributes.setAttributeMap
import io.opentelemetry.kotlin.behavior.OpenTelemetryBehavior
import io.opentelemetry.kotlin.behavior.ResourceBehavior
import io.opentelemetry.kotlin.behavior.logging.LogRecordLimitsBehavior
import io.opentelemetry.kotlin.behavior.logging.LogRecordProcessorBehavior
import io.opentelemetry.kotlin.behavior.metrics.MetricReaderBehavior
import io.opentelemetry.kotlin.behavior.tracing.SamplerBehavior
import io.opentelemetry.kotlin.behavior.tracing.SpanLimitsBehavior
import io.opentelemetry.kotlin.behavior.tracing.SpanProcessorBehavior
import io.opentelemetry.kotlin.factory.CompatIdGenerator
import io.opentelemetry.kotlin.factory.CompatResourceFactory
import io.opentelemetry.kotlin.factory.IdGenerator
import io.opentelemetry.kotlin.factory.toIdGenerator
import io.opentelemetry.kotlin.logging.LoggerProvider
import io.opentelemetry.kotlin.metrics.MeterProvider
import io.opentelemetry.kotlin.resource.Resource
import io.opentelemetry.kotlin.resource.SdkMode
import io.opentelemetry.kotlin.resource.detectResource
import io.opentelemetry.kotlin.resource.sdkDefaultResource
import io.opentelemetry.kotlin.semconv.ServiceAttributes
import io.opentelemetry.kotlin.tracing.TracerProvider

/**
 * [OpenTelemetryBehavior] should be preferred to using this class. This will be removed eventually.
 */
@OptIn(ExperimentalApi::class)
internal class CompatSdkConfigFactory(
    private val cfg: CompatOpenTelemetryConfig,
    behavior: OpenTelemetryBehavior,
    private val clock: Clock,
) {

    val idGenerator: IdGenerator =
        behavior.tracerProvider?.idGenerator?.toIdGenerator(cfg.sdkErrorHandler)
            ?: CompatIdGenerator()

    val spanLimits: SpanLimitsBehavior =
        behavior.tracerProvider?.spanLimits ?: SpanLimitsBehavior()

    val logRecordLimits: LogRecordLimitsBehavior =
        behavior.loggerProvider?.logRecordLimits ?: LogRecordLimitsBehavior()

    private val sampler: SamplerBehavior? = behavior.tracerProvider?.sampler

    private val spanProcessors: List<SpanProcessorBehavior> = behavior.tracerProvider?.processors ?: emptyList()

    private val logProcessors: List<LogRecordProcessorBehavior> = behavior.loggerProvider?.processors ?: emptyList()

    private val metricReaders: List<MetricReaderBehavior> = behavior.meterProvider?.readers ?: emptyList()

    private val exemplarFilter = behavior.meterProvider?.exemplarFilter

    val baseResource: Resource = CompatResourceFactory.sdkDefaultResource(SdkMode.COMPAT)
        .merge(
            cfg.resourceDetectionConfig.detectors.detectResource(
                factory = CompatResourceFactory,
                errorHandler = cfg.sdkErrorHandler,
                detectorNames = behavior.resource?.detection?.detectorNames,
                includedAttributes = behavior.resource?.detection?.includedAttributes,
                excludedAttributes = behavior.resource?.detection?.excludedAttributes,
            )
        )
        .merge(behavior.resource?.toResource() ?: CompatResourceFactory.empty)

    fun buildTracerProvider(): TracerProvider {
        cfg.tracerProviderConfig.applyResolvedSampler(sampler)
        cfg.tracerProviderConfig.applyResolvedProcessors(spanProcessors)
        return cfg.tracerProviderConfig.build(clock, idGenerator, baseResource, spanLimits, cfg.shutdownTimeoutMs)
    }

    fun buildLoggerProvider(): LoggerProvider {
        cfg.loggerProviderConfig.applyResolvedProcessors(logProcessors)
        return cfg.loggerProviderConfig.build(clock, baseResource, logRecordLimits, cfg.shutdownTimeoutMs)
    }

    fun buildMeterProvider(): MeterProvider {
        cfg.meterProviderConfig.applyResolvedExemplarFilter(exemplarFilter)
        cfg.meterProviderConfig.applyResolvedReaders(metricReaders)
        return cfg.meterProviderConfig.build(clock, baseResource, cfg.shutdownTimeoutMs)
    }
}

private fun ResourceBehavior.toResource(): Resource = CompatResourceFactory.create(schemaUrl) {
    val attrs = attributes.orEmpty().toMutableMap()
    serviceName?.let { attrs[ServiceAttributes.SERVICE_NAME] = it }
    setAttributeMap(attrs)
}
