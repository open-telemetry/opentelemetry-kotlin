package io.opentelemetry.kotlin.init

import io.opentelemetry.exporter.logging.SystemOutLogRecordExporter
import io.opentelemetry.kotlin.COMPAT_DEFAULT_TIMEOUT_MS
import io.opentelemetry.kotlin.Clock
import io.opentelemetry.kotlin.ExperimentalApi
import io.opentelemetry.kotlin.aliases.OtelJavaContext
import io.opentelemetry.kotlin.aliases.OtelJavaLogRecordProcessor
import io.opentelemetry.kotlin.aliases.OtelJavaLoggerConfig
import io.opentelemetry.kotlin.aliases.OtelJavaReadWriteLogRecord
import io.opentelemetry.kotlin.aliases.OtelJavaResource
import io.opentelemetry.kotlin.aliases.OtelJavaScopeConfigurator
import io.opentelemetry.kotlin.aliases.OtelJavaSdkLoggerProvider
import io.opentelemetry.kotlin.aliases.OtelJavaSdkLoggerProviderBuilder
import io.opentelemetry.kotlin.aliases.OtelJavaSdkLoggerProviderUtil
import io.opentelemetry.kotlin.attributes.AttributesMutator
import io.opentelemetry.kotlin.attributes.CompatAttributesModel
import io.opentelemetry.kotlin.attributes.attrsFromMap
import io.opentelemetry.kotlin.attributes.setAttributeMap
import io.opentelemetry.kotlin.behavior.AttributeLimitsBehavior
import io.opentelemetry.kotlin.behavior.logging.BatchLogRecordProcessorBehavior
import io.opentelemetry.kotlin.behavior.logging.LogRecordLimitsBehavior
import io.opentelemetry.kotlin.behavior.logging.LogRecordProcessorBehavior
import io.opentelemetry.kotlin.behavior.logging.LoggerProviderBehavior
import io.opentelemetry.kotlin.behavior.logging.SimpleLogRecordProcessorBehavior
import io.opentelemetry.kotlin.config.dsl.ExportConfigDslImpl
import io.opentelemetry.kotlin.config.dsl.logging.LogRecordLimitsConfigDslImpl
import io.opentelemetry.kotlin.error.SdkError
import io.opentelemetry.kotlin.error.SdkErrorHandler
import io.opentelemetry.kotlin.error.SdkErrorSeverity
import io.opentelemetry.kotlin.error.guardOrDefault
import io.opentelemetry.kotlin.error.reportError
import io.opentelemetry.kotlin.logging.LoggerConfigurator
import io.opentelemetry.kotlin.logging.LoggerProvider
import io.opentelemetry.kotlin.logging.LoggerProviderAdapter
import io.opentelemetry.kotlin.logging.export.LogRecordProcessor
import io.opentelemetry.kotlin.logging.export.OtelJavaLogRecordProcessorAdapter
import io.opentelemetry.kotlin.logging.toOtelJavaSeverityNumber
import io.opentelemetry.kotlin.resource.Resource
import io.opentelemetry.kotlin.resource.ResourceAdapter
import io.opentelemetry.kotlin.scope.toOtelKotlinInstrumentationScopeInfo
import io.opentelemetry.kotlin.semconv.ServiceAttributes
import java.util.concurrent.TimeUnit
import io.opentelemetry.sdk.logs.export.BatchLogRecordProcessor as OtelJavaBatchLogRecordProcessor
import io.opentelemetry.sdk.logs.export.SimpleLogRecordProcessor as OtelJavaSimpleLogRecordProcessor

@OptIn(ExperimentalApi::class)
internal class CompatLoggerProviderConfig(
    private val clock: Clock,
    private val sdkErrorHandler: SdkErrorHandler,
) : LoggerProviderConfigDsl {

    private val builder: OtelJavaSdkLoggerProviderBuilder = OtelJavaSdkLoggerProvider.builder()

    internal var logRecordLimits: AttributeLimitsBehavior = AttributeLimitsBehavior()
        private set
    private var loggerConfigurator: LoggerConfigurator? = null
    override var serviceName: String? = null
        set(value) {
            field = value
            value?.let { resourceAttrs.setStringAttribute(ServiceAttributes.SERVICE_NAME, it) }
        }

    private val resourceAttrs = CompatAttributesModel()
    private var resourceSchemaUrl: String? = null
    private val logRecordLimitsDsl = LogRecordLimitsConfigDslImpl()

    // Only the last export {} call is used, so its processor is built when the provider is built.
    // Building earlier calls' processors would leave them without a shutdown.
    private var exportAction: (ExportConfigDsl.() -> LogRecordProcessor)? = null
    private var exportConfigured = false

    override fun resource(schemaUrl: String?, attributes: AttributesMutator.() -> Unit) {
        resourceSchemaUrl = schemaUrl
        resourceAttrs.apply(attributes)
    }

    override fun resource(map: Map<String, Any>) {
        resourceAttrs.apply { setAttributeMap(map) }
    }

    override fun export(action: ExportConfigDsl.() -> LogRecordProcessor) {
        exportConfigured = true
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

    internal fun applyResolvedProcessors(behaviors: List<LogRecordProcessorBehavior>) {
        if (exportAction != null) {
            return
        }
        for (behavior in behaviors) {
            val exporter = SystemOutLogRecordExporter.create()
            when (behavior) {
                is SimpleLogRecordProcessorBehavior -> {
                    if (behavior.exporter?.console != null) {
                        builder.addLogRecordProcessor(OtelJavaSimpleLogRecordProcessor.create(exporter))
                    }
                }
                is BatchLogRecordProcessorBehavior -> {
                    if (behavior.exporter?.console != null) {
                        val batchBuilder = OtelJavaBatchLogRecordProcessor.builder(exporter)
                        behavior.scheduleDelay?.let { batchBuilder.setScheduleDelay(it, TimeUnit.MILLISECONDS) }
                        behavior.exportTimeout?.let { batchBuilder.setExporterTimeout(it, TimeUnit.MILLISECONDS) }
                        behavior.maxQueueSize?.let { batchBuilder.setMaxQueueSize(it) }
                        behavior.maxExportBatchSize?.let { batchBuilder.setMaxExportBatchSize(it) }
                        builder.addLogRecordProcessor(batchBuilder.build())
                    }
                }
            }
        }
    }

    override fun logRecordLimits(action: LogRecordLimitsConfigDsl.() -> Unit) {
        logRecordLimitsDsl.action()
    }

    override fun loggerConfigurator(configurator: LoggerConfigurator) {
        loggerConfigurator = configurator
    }

    private fun applyLoggerConfigurator(configurator: LoggerConfigurator) {
        val scopeConfigurator = OtelJavaScopeConfigurator<OtelJavaLoggerConfig> { javaScope ->
            val scope = javaScope.toOtelKotlinInstrumentationScopeInfo()
            val config = configurator.loggerConfig(scope)
            OtelJavaLoggerConfig.builder()
                .setEnabled(config.enabled)
                .setMinimumSeverity(config.minimumSeverity.toOtelJavaSeverityNumber())
                .setTraceBased(config.traceBased)
                .build()
        }
        OtelJavaSdkLoggerProviderUtil.setLoggerConfigurator(builder, scopeConfigurator)
    }

    fun build(
        clock: Clock,
        baseResource: Resource = ResourceAdapter(OtelJavaResource.builder().build()),
        logRecordLimits: LogRecordLimitsBehavior,
        timeoutMs: Long = COMPAT_DEFAULT_TIMEOUT_MS,
    ): LoggerProvider {
        this.logRecordLimits = logRecordLimits
        val otelJavaLogLimits = logRecordLimits.toOtelJavaLogLimits()
        builder.setLogLimits { otelJavaLogLimits }
        loggerConfigurator?.let(::applyLoggerConfigurator)
        val resource = ResourceAdapter(
            OtelJavaResource.create(resourceAttrs.otelJavaAttributes(), resourceSchemaUrl)
        )
        val merged = baseResource.merge(resource)
        if (merged.attributes.isNotEmpty() || merged.schemaUrl != null) {
            val attrs = attrsFromMap(merged.attributes)
            builder.setResource(OtelJavaResource.create(attrs, merged.schemaUrl))
        }
        builder.setClock(clock.toOtelJavaClock())
        exportAction?.let { action ->
            sdkErrorHandler.guardOrDefault(null, EXPORT_FAILED) { ExportConfigDslImpl(clock, sdkErrorHandler).action() }
        }?.let { processor ->
            builder.addLogRecordProcessor(OtelJavaLogRecordProcessorAdapter(processor, sdkErrorHandler, timeoutMs))
        }
        builder.addLogRecordProcessor(object : OtelJavaLogRecordProcessor by OtelJavaLogRecordProcessor.composite() {
            override fun onEmit(context: OtelJavaContext, logRecord: OtelJavaReadWriteLogRecord) {
                val data = logRecord.toLogRecordData()
                if (data.totalAttributeCount > data.attributes.size()) {
                    sdkErrorHandler.reportError(
                        SdkError.ApiMisuse(
                            api = "Logger.emit",
                            message = "Attribute dropped because a log record limit was reached.",
                            severity = SdkErrorSeverity.WARNING,
                        )
                    )
                }
            }
        })
        return LoggerProviderAdapter(builder.build(), sdkErrorHandler, timeoutMs)
    }

    fun toBehavior(): LoggerProviderBehavior =
        LoggerProviderBehavior(
            logRecordLimits = logRecordLimitsDsl.toBehavior(),
        )
}
