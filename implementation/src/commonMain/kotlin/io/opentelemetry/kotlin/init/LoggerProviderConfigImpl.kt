package io.opentelemetry.kotlin.init

import io.opentelemetry.kotlin.Clock
import io.opentelemetry.kotlin.behavior.logging.BatchLogRecordProcessorBehavior
import io.opentelemetry.kotlin.behavior.logging.LogRecordProcessorBehavior
import io.opentelemetry.kotlin.behavior.logging.LoggerProviderBehavior
import io.opentelemetry.kotlin.behavior.logging.SimpleLogRecordProcessorBehavior
import io.opentelemetry.kotlin.config.dsl.ExportConfigDslImpl
import io.opentelemetry.kotlin.config.dsl.ResourceConfigDslImpl
import io.opentelemetry.kotlin.config.dsl.logging.LogRecordLimitsConfigDslImpl
import io.opentelemetry.kotlin.error.SdkError
import io.opentelemetry.kotlin.error.SdkErrorHandler
import io.opentelemetry.kotlin.error.SdkErrorSeverity
import io.opentelemetry.kotlin.error.guardOrDefault
import io.opentelemetry.kotlin.error.reportError
import io.opentelemetry.kotlin.export.BatchTelemetryDefaults
import io.opentelemetry.kotlin.init.config.LoggingConfig
import io.opentelemetry.kotlin.logging.LoggerConfigImpl
import io.opentelemetry.kotlin.logging.LoggerConfigurator
import io.opentelemetry.kotlin.logging.export.LogRecordProcessor
import io.opentelemetry.kotlin.logging.export.batchLogRecordProcessor
import io.opentelemetry.kotlin.logging.export.compositeLogRecordProcessor
import io.opentelemetry.kotlin.logging.export.simpleLogRecordProcessor
import io.opentelemetry.kotlin.logging.export.stdoutLogRecordExporter
import io.opentelemetry.kotlin.resource.Resource
import kotlin.time.Duration.Companion.milliseconds

internal class LoggerProviderConfigImpl(
    private val clock: Clock,
    private val sdkErrorHandler: SdkErrorHandler,
    private val resourceConfig: ResourceConfigDslImpl = ResourceConfigDslImpl()
) : LoggerProviderConfigDsl, ResourceConfigDsl by resourceConfig {

    // Only the last export {} call is used, so its processor is built when the provider is built.
    // Building earlier calls' processors would leave them without a shutdown.
    private var exportAction: (ExportConfigDsl.() -> LogRecordProcessor)? = null
    private val logRecordLimits = LogRecordLimitsConfigDslImpl()
    private val defaultLoggerConfig = LoggerConfigImpl(true)
    private var loggerConfigurator: LoggerConfigurator = LoggerConfigurator {
        defaultLoggerConfig
    }

    override fun export(action: ExportConfigDsl.() -> LogRecordProcessor) {
        if (exportAction != null) {
            sdkErrorHandler.reportError(
                SdkError.ApiMisuse(
                    api = "LoggerProviderConfigDsl.export",
                    message = EXPORT_CALLED_AGAIN,
                    severity = SdkErrorSeverity.WARNING,
                )
            )
        }
        exportAction = action
    }

    override fun logRecordLimits(action: LogRecordLimitsConfigDsl.() -> Unit) {
        logRecordLimits.action()
    }

    override fun loggerConfigurator(configurator: LoggerConfigurator) {
        loggerConfigurator = configurator
    }

    @Suppress("SpreadOperator")
    fun generateLoggingConfig(
        base: Resource,
        processorBehaviors: List<LogRecordProcessorBehavior> = emptyList(),
    ): LoggingConfig {
        val resolvedProcessor = if (exportAction != null) {
            buildExportedProcessor()
        } else {
            processorBehaviors
                .mapNotNull(::processorFromBehavior)
                .takeIf { it.isNotEmpty() }
                ?.let { processors ->
                    ExportConfigDslImpl(clock, sdkErrorHandler)
                        .compositeLogRecordProcessor(*processors.toTypedArray())
                }
        }
        return LoggingConfig(
            processor = resolvedProcessor,
            resource = base.merge(resourceConfig.toBehavior().toResource()),
            sdkErrorHandler = sdkErrorHandler,
            loggerConfigurator = loggerConfigurator,
        )
    }

    fun toBehavior(): LoggerProviderBehavior =
        LoggerProviderBehavior(
            logRecordLimits = logRecordLimits.toBehavior(),
        )

    private fun processorFromBehavior(behavior: LogRecordProcessorBehavior?): LogRecordProcessor? {
        behavior ?: return null
        return ExportConfigDslImpl(clock, sdkErrorHandler).run {
            val exporter = stdoutLogRecordExporter()
            when (behavior) {
                is SimpleLogRecordProcessorBehavior -> {
                    if (behavior.exporter?.console == null) {
                        return null
                    }
                    simpleLogRecordProcessor(exporter)
                }
                is BatchLogRecordProcessorBehavior -> {
                    if (behavior.exporter?.console == null) {
                        return null
                    }
                    batchLogRecordProcessor(
                        exporter = stdoutLogRecordExporter(),
                        scheduleDelay = (behavior.scheduleDelay ?: BatchTelemetryDefaults.LOG_SCHEDULE_DELAY_MS).milliseconds,
                        exportTimeout = (behavior.exportTimeout ?: BatchTelemetryDefaults.EXPORT_TIMEOUT_MS).milliseconds,
                        maxQueueSize = behavior.maxQueueSize ?: BatchTelemetryDefaults.MAX_QUEUE_SIZE,
                        maxExportBatchSize = behavior.maxExportBatchSize ?: BatchTelemetryDefaults.MAX_EXPORT_BATCH_SIZE
                    )
                }
            }
        }
    }

    private fun buildExportedProcessor(): LogRecordProcessor? = exportAction?.let { action ->
        sdkErrorHandler.guardOrDefault(null, EXPORT_FAILED) { ExportConfigDslImpl(clock, sdkErrorHandler).action() }
    }
}
