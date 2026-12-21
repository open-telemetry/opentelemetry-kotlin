package io.opentelemetry.kotlin.init

import io.opentelemetry.exporter.logging.LoggingSpanExporter
import io.opentelemetry.kotlin.COMPAT_DEFAULT_TIMEOUT_MS
import io.opentelemetry.kotlin.Clock
import io.opentelemetry.kotlin.ExperimentalApi
import io.opentelemetry.kotlin.aliases.OtelJavaIdGenerator
import io.opentelemetry.kotlin.aliases.OtelJavaReadableSpan
import io.opentelemetry.kotlin.aliases.OtelJavaResource
import io.opentelemetry.kotlin.aliases.OtelJavaScopeConfigurator
import io.opentelemetry.kotlin.aliases.OtelJavaSdkTracerProvider
import io.opentelemetry.kotlin.aliases.OtelJavaSdkTracerProviderBuilder
import io.opentelemetry.kotlin.aliases.OtelJavaSdkTracerProviderUtil
import io.opentelemetry.kotlin.aliases.OtelJavaSpanProcessor
import io.opentelemetry.kotlin.aliases.OtelJavaTracerConfig
import io.opentelemetry.kotlin.attributes.AttributesMutator
import io.opentelemetry.kotlin.attributes.CompatAttributesModel
import io.opentelemetry.kotlin.attributes.attrsFromMap
import io.opentelemetry.kotlin.attributes.setAttributeMap
import io.opentelemetry.kotlin.behavior.tracing.BatchSpanProcessorBehavior
import io.opentelemetry.kotlin.behavior.tracing.SamplerBehavior
import io.opentelemetry.kotlin.behavior.tracing.SimpleSpanProcessorBehavior
import io.opentelemetry.kotlin.behavior.tracing.SpanLimitsBehavior
import io.opentelemetry.kotlin.behavior.tracing.SpanProcessorBehavior
import io.opentelemetry.kotlin.behavior.tracing.TracerProviderBehavior
import io.opentelemetry.kotlin.config.dsl.ExportConfigDslImpl
import io.opentelemetry.kotlin.config.dsl.tracing.SpanLimitsConfigDslImpl
import io.opentelemetry.kotlin.error.SdkError
import io.opentelemetry.kotlin.error.SdkErrorHandler
import io.opentelemetry.kotlin.error.SdkErrorSeverity
import io.opentelemetry.kotlin.error.guardOrDefault
import io.opentelemetry.kotlin.error.reportError
import io.opentelemetry.kotlin.factory.IdGenerator
import io.opentelemetry.kotlin.factory.OtelJavaIdGeneratorAdapter
import io.opentelemetry.kotlin.resource.Resource
import io.opentelemetry.kotlin.resource.ResourceAdapter
import io.opentelemetry.kotlin.scope.toOtelKotlinInstrumentationScopeInfo
import io.opentelemetry.kotlin.semconv.ServiceAttributes
import io.opentelemetry.kotlin.tracing.TracerConfigurator
import io.opentelemetry.kotlin.tracing.TracerProvider
import io.opentelemetry.kotlin.tracing.TracerProviderAdapter
import io.opentelemetry.kotlin.tracing.export.OtelJavaSpanProcessorAdapter
import io.opentelemetry.kotlin.tracing.export.SpanProcessor
import io.opentelemetry.kotlin.tracing.sampling.CompatSamplerConfig
import io.opentelemetry.kotlin.tracing.sampling.OtelJavaSamplerAdapter
import io.opentelemetry.kotlin.tracing.sampling.Sampler
import io.opentelemetry.kotlin.tracing.sampling.SamplerAdapter
import io.opentelemetry.kotlin.tracing.sampling.toSampler
import java.util.concurrent.TimeUnit
import io.opentelemetry.sdk.trace.export.BatchSpanProcessor as OtelJavaBatchSpanProcessor
import io.opentelemetry.sdk.trace.export.SimpleSpanProcessor as OtelJavaSimpleSpanProcessor

@OptIn(ExperimentalApi::class)
internal class CompatTracerProviderConfig(
    private val clock: Clock,
    private val sdkErrorHandler: SdkErrorHandler,
) : TracerProviderConfigDsl {

    private val builder: OtelJavaSdkTracerProviderBuilder = OtelJavaSdkTracerProvider.builder()
    internal val spanLimitsConfig = CompatSpanLimitsConfig()
    private var tracerConfigurator: TracerConfigurator? = null
    private val resourceAttrs = CompatAttributesModel()
    private var resourceSchemaUrl: String? = null
    private val spanLimitsDsl = SpanLimitsConfigDslImpl()
    private var sampler: Sampler? = null

    // Only the last export {} call is used, so its processor is built when the provider is built.
    // Building earlier calls' processors would leave them without a shutdown.
    private var exportAction: (ExportConfigDsl.() -> SpanProcessor)? = null

    override var serviceName: String? = null
        set(value) {
            field = value
            value?.let { resourceAttrs.setStringAttribute(ServiceAttributes.SERVICE_NAME, it) }
        }

    override fun resource(schemaUrl: String?, attributes: AttributesMutator.() -> Unit) {
        resourceSchemaUrl = schemaUrl
        resourceAttrs.apply(attributes)
    }

    override fun resource(map: Map<String, Any>) {
        resourceAttrs.apply { setAttributeMap(map) }
    }

    override fun spanLimits(action: SpanLimitsConfigDsl.() -> Unit) {
        spanLimitsDsl.action()
    }

    override fun export(action: ExportConfigDsl.() -> SpanProcessor) {
        if (exportAction != null) {
            sdkErrorHandler.reportError(
                SdkError.ApiMisuse(
                    api = "TracerProviderConfigDsl.export",
                    message = EXPORT_CALLED_AGAIN,
                    severity = SdkErrorSeverity.WARNING,
                )
            )
        }
        exportAction = action
    }

    override fun sampler(action: SamplerConfigDsl.() -> Sampler) {
        sampler = buildSampler { action() }
    }

    internal fun applyResolvedSampler(behavior: SamplerBehavior?) {
        if (sampler != null || behavior == null) {
            return
        }
        sampler = buildSampler { toSampler(behavior) }
    }

    private fun buildSampler(action: SamplerConfigDsl.() -> Sampler): Sampler =
        sdkErrorHandler.guardOrDefault(defaultSampler, "Failed to create sampler, using default") {
            newSamplerDsl.action()
        }

    internal fun applyResolvedProcessors(behaviors: List<SpanProcessorBehavior>) {
        if (exportAction != null) {
            return
        }
        for (behavior in behaviors) {
            val exporter = LoggingSpanExporter.create()
            when (behavior) {
                is SimpleSpanProcessorBehavior -> {
                    if (behavior.exporter?.console != null) {
                        builder.addSpanProcessor(OtelJavaSimpleSpanProcessor.create(exporter))
                    }
                }
                is BatchSpanProcessorBehavior -> {
                    if (behavior.exporter?.console != null) {
                        val batchBuilder = OtelJavaBatchSpanProcessor.builder(exporter)
                        behavior.scheduleDelay?.let { batchBuilder.setScheduleDelay(it, TimeUnit.MILLISECONDS) }
                        behavior.exportTimeout?.let { batchBuilder.setExporterTimeout(it, TimeUnit.MILLISECONDS) }
                        behavior.maxQueueSize?.let { batchBuilder.setMaxQueueSize(it) }
                        behavior.maxExportBatchSize?.let { batchBuilder.setMaxExportBatchSize(it) }
                        builder.addSpanProcessor(batchBuilder.build())
                    }
                }
            }
        }
    }

    private var shutdownTimeoutMs: Long = COMPAT_DEFAULT_TIMEOUT_MS
    private val newSamplerDsl: SamplerConfigDsl = CompatSamplerConfig(sdkErrorHandler) { shutdownTimeoutMs }

    private val defaultSampler: Sampler = newSamplerDsl.parentBased(root = newSamplerDsl.alwaysOn())

    private fun setSampler(sampler: Sampler, timeoutMs: Long) {
        val otelJavaSampler = when (sampler) {
            is SamplerAdapter -> sampler.impl
            else -> OtelJavaSamplerAdapter(sampler, sdkErrorHandler) { timeoutMs }
        }
        builder.setSampler(otelJavaSampler)
    }

    override fun tracerConfigurator(configurator: TracerConfigurator) {
        tracerConfigurator = configurator
    }

    private fun applyTracerConfigurator(configurator: TracerConfigurator) {
        val scopeConfigurator = OtelJavaScopeConfigurator<OtelJavaTracerConfig> { javaScope ->
            val scope = javaScope.toOtelKotlinInstrumentationScopeInfo()
            when (configurator.tracerConfig(scope).enabled) {
                true -> OtelJavaTracerConfig.enabled()
                false -> OtelJavaTracerConfig.disabled()
            }
        }
        OtelJavaSdkTracerProviderUtil.setTracerConfigurator(builder, scopeConfigurator)
    }

    fun build(
        clock: Clock,
        idGenerator: IdGenerator,
        baseResource: Resource = ResourceAdapter(OtelJavaResource.builder().build()),
        spanLimits: SpanLimitsBehavior,
        timeoutMs: Long = COMPAT_DEFAULT_TIMEOUT_MS,
    ): TracerProvider {
        builder.setIdGenerator(
            when (idGenerator) {
                is OtelJavaIdGenerator -> idGenerator
                else -> OtelJavaIdGeneratorAdapter(idGenerator)
            }
        )
        spanLimitsConfig.attributeCountLimit = spanLimits.attributeCountLimit
        spanLimitsConfig.attributeValueLengthLimit = spanLimits.attributeValueLengthLimit
        spanLimitsConfig.linkCountLimit = spanLimits.linkCountLimit
        spanLimitsConfig.eventCountLimit = spanLimits.eventCountLimit
        spanLimitsConfig.attributeCountPerEventLimit = spanLimits.attributeCountPerEventLimit
        spanLimitsConfig.attributeCountPerLinkLimit = spanLimits.attributeCountPerLinkLimit
        builder.setSpanLimits(spanLimitsConfig.build())
        tracerConfigurator?.let(::applyTracerConfigurator)
        val resource = ResourceAdapter(
            OtelJavaResource.create(resourceAttrs.otelJavaAttributes(), resourceSchemaUrl)
        )
        val merged = baseResource.merge(resource)
        if (merged.attributes.isNotEmpty() || merged.schemaUrl != null) {
            val attrs = attrsFromMap(merged.attributes)
            builder.setResource(OtelJavaResource.create(attrs, merged.schemaUrl))
        }
        shutdownTimeoutMs = timeoutMs
        builder.setClock(clock.toOtelJavaClock())
        sampler?.let { setSampler(it, timeoutMs) }
        exportAction?.let { action ->
            sdkErrorHandler.guardOrDefault(null, EXPORT_FAILED) { ExportConfigDslImpl(clock, sdkErrorHandler).action() }
        }?.let { processor ->
            builder.addSpanProcessor(OtelJavaSpanProcessorAdapter(processor, sdkErrorHandler, timeoutMs))
        }
        builder.addSpanProcessor(object : OtelJavaSpanProcessor by OtelJavaSpanProcessor.composite() {
            override fun isEndRequired(): Boolean = true

            override fun onEnd(span: OtelJavaReadableSpan) {
                val data = span.toSpanData()
                val droppedSpanData = data.totalAttributeCount > data.attributes.size() ||
                    data.totalRecordedEvents > data.events.size ||
                    data.totalRecordedLinks > data.links.size
                val droppedNestedAttributes = data.events.any { it.totalAttributeCount > it.attributes.size() } ||
                    data.links.any { it.totalAttributeCount > it.attributes.size() }
                if (droppedSpanData || droppedNestedAttributes) {
                    sdkErrorHandler.reportError(
                        SdkError.ApiMisuse(
                            api = "Span.end",
                            message = "Span attributes, events or links dropped because a limit was reached.",
                            severity = SdkErrorSeverity.WARNING,
                        )
                    )
                }
            }
        })
        return TracerProviderAdapter(builder.build(), sdkErrorHandler, timeoutMs)
    }

    fun toBehavior(): TracerProviderBehavior =
        TracerProviderBehavior(
            spanLimits = spanLimitsDsl.toBehavior()
        )
}
