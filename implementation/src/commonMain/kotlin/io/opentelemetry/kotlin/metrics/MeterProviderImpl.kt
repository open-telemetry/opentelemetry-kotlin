package io.opentelemetry.kotlin.metrics

import io.opentelemetry.kotlin.Clock
import io.opentelemetry.kotlin.ClockImpl
import io.opentelemetry.kotlin.NoopOpenTelemetry
import io.opentelemetry.kotlin.attributes.AttributesMutator
import io.opentelemetry.kotlin.behavior.AttributeLimitsBehavior
import io.opentelemetry.kotlin.error.SdkError
import io.opentelemetry.kotlin.error.SdkErrorSeverity
import io.opentelemetry.kotlin.error.guardOrDefault
import io.opentelemetry.kotlin.error.reportError
import io.opentelemetry.kotlin.error.sdkGuardOrDefault
import io.opentelemetry.kotlin.error.sdkGuardOrDefaultSuspend
import io.opentelemetry.kotlin.export.BatchTelemetryDefaults.FORCE_FLUSH_TIMEOUT_MS
import io.opentelemetry.kotlin.export.BatchTelemetryDefaults.SHUTDOWN_TIMEOUT_MS
import io.opentelemetry.kotlin.export.MutableShutdownState
import io.opentelemetry.kotlin.export.OperationResultCode
import io.opentelemetry.kotlin.export.TelemetryCloseable
import io.opentelemetry.kotlin.export.batchExportOperationConcurrent
import io.opentelemetry.kotlin.init.config.MetricsConfig
import io.opentelemetry.kotlin.provider.ApiProviderImpl

internal class MeterProviderImpl(
    metricsConfig: MetricsConfig,
    private val attributeLimits: AttributeLimitsBehavior,
    clock: Clock = ClockImpl(),
) : MeterProvider, TelemetryCloseable {

    private val sdkErrorHandler = metricsConfig.sdkErrorHandler
    private val shutdownState: MutableShutdownState = MutableShutdownState()
    private val pipelines = metricsConfig.readers.mapNotNull { reader ->
        MetricReaderPipeline(reader, metricsConfig.resource, clock, sdkErrorHandler).takeIf(::registerReader)
    }
    private val noopMeter = NoopOpenTelemetry.meterProvider.getMeter("")

    private val apiProvider by lazy {
        ApiProviderImpl<Meter> { key ->
            MeterImpl(
                instrumentationScopeInfo = key,
                resource = metricsConfig.resource,
                sdkErrorHandler = sdkErrorHandler,
                pipelines = pipelines,
            )
        }
    }

    private fun registerReader(pipeline: MetricReaderPipeline): Boolean =
        sdkErrorHandler.guardOrDefault(false, "MetricReader.register failed") {
            val accepted = pipeline.reader.register(pipeline)
            if (!accepted) {
                sdkErrorHandler.reportError(
                    SdkError.ApiMisuse(
                        api = "MeterProviderConfigDsl.metricReader",
                        message = "MetricReader already belongs to another MeterProvider. Ignoring this reader.",
                        severity = SdkErrorSeverity.WARNING,
                    )
                )
            }
            accepted
        }

    override fun getMeter(
        name: String,
        version: String?,
        schemaUrl: String?,
        attributes: (AttributesMutator.() -> Unit)?,
    ): Meter =
        sdkErrorHandler.sdkGuardOrDefault(noopMeter, "MeterProvider.getMeter failed") {
            shutdownState.ifActiveOrElse(noopMeter) {
                if (name.isEmpty()) {
                    sdkErrorHandler.reportError(
                        SdkError.ApiMisuse(
                            api = "MeterProvider.getMeter",
                            message = "Meter requested without instrumentation scope name",
                            severity = SdkErrorSeverity.WARNING,
                        )
                    )
                }
                val key = apiProvider.createInstrumentationScopeInfo(
                    name,
                    version,
                    schemaUrl,
                    attributes,
                    attributeLimits
                )
                apiProvider.getOrCreate(key)
            }
        }

    override suspend fun forceFlush(): OperationResultCode =
        sdkErrorHandler.sdkGuardOrDefaultSuspend(OperationResultCode.Failure, "MeterProvider.forceFlush failed") {
            batchExportOperationConcurrent(pipelines, sdkErrorHandler, FORCE_FLUSH_TIMEOUT_MS) { it.reader.forceFlush() }
        }

    override suspend fun shutdown(): OperationResultCode =
        sdkErrorHandler.sdkGuardOrDefaultSuspend(OperationResultCode.Failure, "MeterProvider.shutdown failed") {
            shutdownState.shutdown(SHUTDOWN_TIMEOUT_MS) {
                try {
                    batchExportOperationConcurrent(pipelines, sdkErrorHandler, SHUTDOWN_TIMEOUT_MS, MetricReaderPipeline::shutdown)
                } finally {
                    // Cancellation can prevent a reader's shutdown coroutine from starting.
                    pipelines.forEach { it.close() }
                }
            }
        }
}
