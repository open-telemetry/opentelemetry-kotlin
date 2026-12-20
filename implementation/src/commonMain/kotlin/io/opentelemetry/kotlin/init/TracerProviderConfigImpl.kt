package io.opentelemetry.kotlin.init

import io.opentelemetry.kotlin.Clock
import io.opentelemetry.kotlin.behavior.tracing.BatchSpanProcessorBehavior
import io.opentelemetry.kotlin.behavior.tracing.SamplerBehavior
import io.opentelemetry.kotlin.behavior.tracing.SimpleSpanProcessorBehavior
import io.opentelemetry.kotlin.behavior.tracing.SpanProcessorBehavior
import io.opentelemetry.kotlin.behavior.tracing.TracerProviderBehavior
import io.opentelemetry.kotlin.config.dsl.ExportConfigDslImpl
import io.opentelemetry.kotlin.config.dsl.ResourceConfigDslImpl
import io.opentelemetry.kotlin.config.dsl.tracing.SpanLimitsConfigDslImpl
import io.opentelemetry.kotlin.error.SdkError
import io.opentelemetry.kotlin.error.SdkErrorHandler
import io.opentelemetry.kotlin.error.SdkErrorSeverity
import io.opentelemetry.kotlin.error.guardOrDefault
import io.opentelemetry.kotlin.error.reportError
import io.opentelemetry.kotlin.export.BatchTelemetryDefaults
import io.opentelemetry.kotlin.init.config.TracingConfig
import io.opentelemetry.kotlin.resource.Resource
import io.opentelemetry.kotlin.tracing.TracerConfigImpl
import io.opentelemetry.kotlin.tracing.TracerConfigurator
import io.opentelemetry.kotlin.tracing.export.SpanProcessor
import io.opentelemetry.kotlin.tracing.export.batchSpanProcessor
import io.opentelemetry.kotlin.tracing.export.compositeSpanProcessor
import io.opentelemetry.kotlin.tracing.export.simpleSpanProcessor
import io.opentelemetry.kotlin.tracing.export.stdoutSpanExporter
import io.opentelemetry.kotlin.tracing.sampling.Sampler
import io.opentelemetry.kotlin.tracing.sampling.mapToBehavior
import io.opentelemetry.kotlin.tracing.sampling.toSampler
import kotlin.time.Duration.Companion.milliseconds

internal class TracerProviderConfigImpl(
    private val clock: Clock,
    private val sdkErrorHandler: SdkErrorHandler,
    private val resourceConfig: ResourceConfigDslImpl = ResourceConfigDslImpl()
) : TracerProviderConfigDsl, ResourceConfigDsl by resourceConfig {

    // Only the last export {} call is used, so its processor is built when the provider is built.
    // Building earlier calls' processors would leave them without a shutdown.
    private var exportAction: (ExportConfigDsl.() -> SpanProcessor)? = null
    private var samplerAction: (SamplerConfigDsl.() -> Sampler)? = null
    private var samplerBehavior: SamplerBehavior? = null
    private val defaultTracerConfig = TracerConfigImpl(true)
    private var tracerConfigurator: TracerConfigurator = TracerConfigurator {
        defaultTracerConfig
    }
    private val spanLimits = SpanLimitsConfigDslImpl()

    override fun spanLimits(action: SpanLimitsConfigDsl.() -> Unit) {
        spanLimits.action()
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
        samplerAction = action
    }

    override fun tracerConfigurator(configurator: TracerConfigurator) {
        tracerConfigurator = configurator
    }

    @Suppress("SpreadOperator")
    fun generateTracingConfig(
        base: Resource,
        processorBehaviors: List<SpanProcessorBehavior> = emptyList(),
    ): TracingConfig {
        val action = samplerAction ?: { parentBased(root = alwaysOn()) }
        val samplerConfig = SamplerConfigImpl(sdkErrorHandler)
        sdkErrorHandler.guardOrDefault(null, "Failed to capture sampler behavior") {
            samplerConfig.action().let {
                    sampler ->
                samplerBehavior = samplerConfig.mapToBehavior(sampler, sdkErrorHandler)
            }
        }
        val samplerFactory = {
            samplerConfig.action()
        }

        val resolvedProcessor = if (exportAction != null) {
            buildExportedProcessor()
        } else {
            processorBehaviors
                .mapNotNull(::processorFromBehavior)
                .takeIf { it.isNotEmpty() }
                ?.let { processors ->
                    ExportConfigDslImpl(clock, sdkErrorHandler)
                        .compositeSpanProcessor(*processors.toTypedArray())
                }
        }

        return TracingConfig(
            processor = resolvedProcessor,
            resource = base.merge(resourceConfig.toBehavior().toResource()),
            sdkErrorHandler = sdkErrorHandler,
            samplerFactory = samplerFactory,
            tracerConfigurator = tracerConfigurator,
        )
    }

    internal fun applyResolvedSampler(behavior: SamplerBehavior?) {
        if (samplerAction != null || behavior == null) {
            return
        }
        samplerAction = { toSampler(behavior) }
    }

    fun toBehavior(): TracerProviderBehavior {
        return TracerProviderBehavior(
            spanLimits = spanLimits.toBehavior(),
            sampler = samplerBehavior,
        )
    }

    private fun processorFromBehavior(behavior: SpanProcessorBehavior?): SpanProcessor? {
        behavior ?: return null
        return ExportConfigDslImpl(clock, sdkErrorHandler).run {
            val exporter = stdoutSpanExporter()
            when (behavior) {
                is SimpleSpanProcessorBehavior -> {
                    if (behavior.exporter?.console == null) {
                        return null
                    }
                    simpleSpanProcessor(exporter)
                }
                is BatchSpanProcessorBehavior -> {
                    if (behavior.exporter?.console == null) {
                        return null
                    }
                    batchSpanProcessor(
                        exporter = exporter,
                        scheduleDelay = (behavior.scheduleDelay ?: BatchTelemetryDefaults.SPAN_SCHEDULE_DELAY_MS).milliseconds,
                        exportTimeout = (behavior.exportTimeout ?: BatchTelemetryDefaults.EXPORT_TIMEOUT_MS).milliseconds,
                        maxQueueSize = behavior.maxQueueSize ?: BatchTelemetryDefaults.MAX_QUEUE_SIZE,
                        maxExportBatchSize = behavior.maxExportBatchSize ?: BatchTelemetryDefaults.MAX_EXPORT_BATCH_SIZE,
                    )
                }
            }
        }
    }

    private fun buildExportedProcessor(): SpanProcessor? = exportAction?.let { action ->
        sdkErrorHandler.guardOrDefault(null, EXPORT_FAILED) {
            ExportConfigDslImpl(clock, sdkErrorHandler).action()
        }
    }
}
