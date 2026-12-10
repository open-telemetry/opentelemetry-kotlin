package io.opentelemetry.kotlin.init

import io.opentelemetry.kotlin.Clock
import io.opentelemetry.kotlin.behavior.logging.LogRecordProcessorBehavior
import io.opentelemetry.kotlin.behavior.logging.LoggerProviderBehavior
import io.opentelemetry.kotlin.config.dsl.ExportConfigDslImpl
import io.opentelemetry.kotlin.config.dsl.ResourceConfigDslImpl
import io.opentelemetry.kotlin.config.dsl.logging.LogRecordLimitsConfigDslImpl
import io.opentelemetry.kotlin.error.NoopSdkErrorHandler
import io.opentelemetry.kotlin.error.SdkError
import io.opentelemetry.kotlin.error.SdkErrorHandler
import io.opentelemetry.kotlin.error.SdkErrorSeverity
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

    private var processor: LogRecordProcessor? = null
    private val logRecordLimits = LogRecordLimitsConfigDslImpl()
    private val defaultLoggerConfig = LoggerConfigImpl(true)
    private var loggerConfigurator: LoggerConfigurator = LoggerConfigurator {
        defaultLoggerConfig
    }

    override fun export(action: ExportConfigDsl.() -> LogRecordProcessor) {
        if (processor != null) {
            sdkErrorHandler.reportError(
                SdkError.ApiMisuse(
                    api = "LoggerProviderConfigDsl.export",
                    message = "export() should only be called once.",
                    severity = SdkErrorSeverity.WARNING,
                )
            )
            return
        }
        processor = ExportConfigDslImpl(clock, sdkErrorHandler).action()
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
        val resolvedProcessor = processor ?: run {
            val processors = processorBehaviors.mapNotNull { processorFromBehavior(it) }

            val errorHandler = if (processors.isEmpty()) { NoopSdkErrorHandler } else { sdkErrorHandler }
            ExportConfigDslImpl(clock, errorHandler)
                .compositeLogRecordProcessor(*processors.toTypedArray())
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

    private fun processorFromBehavior(processorBehavior: LogRecordProcessorBehavior?): LogRecordProcessor? {
        val simple = processorBehavior?.simple
        val batch = processorBehavior?.batch
        if (simple?.exporter?.console == null && batch?.exporter?.console == null) {
            return null
        }
        return ExportConfigDslImpl(clock, sdkErrorHandler).run {
            when {
                batch != null -> batchLogRecordProcessor(
                    exporter = stdoutLogRecordExporter(),
                    scheduleDelay = (batch.scheduleDelay ?: BatchTelemetryDefaults.LOG_SCHEDULE_DELAY_MS).milliseconds,
                    exportTimeout = (batch.exportTimeout ?: BatchTelemetryDefaults.EXPORT_TIMEOUT_MS).milliseconds,
                    maxQueueSize = batch.maxQueueSize ?: BatchTelemetryDefaults.MAX_QUEUE_SIZE,
                    maxExportBatchSize = batch.maxExportBatchSize ?: BatchTelemetryDefaults.MAX_EXPORT_BATCH_SIZE
                )
                simple != null -> simpleLogRecordProcessor(stdoutLogRecordExporter())
                else -> null
            }
        }
    }
}
