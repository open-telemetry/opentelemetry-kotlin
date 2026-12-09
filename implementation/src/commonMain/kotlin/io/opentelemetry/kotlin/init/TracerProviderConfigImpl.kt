package io.opentelemetry.kotlin.init

import io.opentelemetry.kotlin.Clock
import io.opentelemetry.kotlin.behavior.tracing.SamplerBehavior
import io.opentelemetry.kotlin.behavior.tracing.SpanProcessorBehavior
import io.opentelemetry.kotlin.behavior.tracing.TracerProviderBehavior
import io.opentelemetry.kotlin.config.dsl.ExportConfigDslImpl
import io.opentelemetry.kotlin.config.dsl.ResourceConfigDslImpl
import io.opentelemetry.kotlin.config.dsl.tracing.SpanLimitsConfigDslImpl
import io.opentelemetry.kotlin.error.NoopSdkErrorHandler
import io.opentelemetry.kotlin.error.SdkErrorHandler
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
import io.opentelemetry.kotlin.tracing.sampling.toSampler
import kotlin.time.Duration.Companion.milliseconds

internal class TracerProviderConfigImpl(
    private val clock: Clock,
    private val sdkErrorHandler: SdkErrorHandler,
    private val resourceConfig: ResourceConfigDslImpl = ResourceConfigDslImpl()
) : TracerProviderConfigDsl, ResourceConfigDsl by resourceConfig {

    private val processors = mutableListOf<SpanProcessor>()
    private var samplerAction: (SamplerConfigDsl.() -> Sampler)? = null
    private val defaultTracerConfig = TracerConfigImpl(true)
    private var tracerConfigurator: TracerConfigurator = TracerConfigurator {
        defaultTracerConfig
    }
    private val spanLimits = SpanLimitsConfigDslImpl()

    override fun spanLimits(action: SpanLimitsConfigDsl.() -> Unit) {
        spanLimits.action()
    }

    override fun export(action: ExportConfigDsl.() -> SpanProcessor) {
        processors += ExportConfigDslImpl(clock, sdkErrorHandler).action()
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

        val resolvedProcessor = when (processors.size) {
            0 -> processorFromBehaviors(processorBehaviors)
            1 -> processors.single()
            else -> ExportConfigDslImpl(clock, sdkErrorHandler).compositeSpanProcessor(*processors.toTypedArray())
        }

        return TracingConfig(
            processor = resolvedProcessor,
            resource = base.merge(resourceConfig.toBehavior().toResource()),
            sdkErrorHandler = sdkErrorHandler,
            samplerFactory = { SamplerConfigImpl(sdkErrorHandler).action() },
            tracerConfigurator = tracerConfigurator,
        )
    }

    internal fun applyResolvedSampler(behavior: SamplerBehavior?) {
        if (samplerAction != null || behavior == null) {
            return
        }
        samplerAction = { toSampler(behavior) }
    }

    fun toBehavior(): TracerProviderBehavior =
        TracerProviderBehavior(
            spanLimits = spanLimits.toBehavior()
        )

    @Suppress("SpreadOperator")
    private fun processorFromBehaviors(behaviors: List<SpanProcessorBehavior>): SpanProcessor {
        val resolved = behaviors.mapNotNull { processorFromBehavior(it) }

        val errorHandler = if (resolved.isEmpty()) { NoopSdkErrorHandler } else { sdkErrorHandler }
        return ExportConfigDslImpl(clock, errorHandler)
            .compositeSpanProcessor(*resolved.toTypedArray())
    }

    private fun processorFromBehavior(behavior: SpanProcessorBehavior?): SpanProcessor? {
        val simple = behavior?.simple
        val batch = behavior?.batch
        val console = batch?.exporter?.console ?: simple?.exporter?.console
        if (console == null) {
            return null
        }
        return ExportConfigDslImpl(clock, sdkErrorHandler).run {
            val exporter = stdoutSpanExporter()
            // An explicit simple processor wins when batch settings were merged from a lower layer.
            if (batch != null && simple == null) {
                batchSpanProcessor(
                    exporter = exporter,
                    scheduleDelay = (batch.scheduleDelay ?: BatchTelemetryDefaults.SPAN_SCHEDULE_DELAY_MS).milliseconds,
                    exportTimeout = (batch.exportTimeout ?: BatchTelemetryDefaults.EXPORT_TIMEOUT_MS).milliseconds,
                    maxQueueSize = batch.maxQueueSize ?: BatchTelemetryDefaults.MAX_QUEUE_SIZE,
                    maxExportBatchSize = batch.maxExportBatchSize ?: BatchTelemetryDefaults.MAX_EXPORT_BATCH_SIZE,
                )
            } else {
                simpleSpanProcessor(exporter)
            }
        }
    }
}
