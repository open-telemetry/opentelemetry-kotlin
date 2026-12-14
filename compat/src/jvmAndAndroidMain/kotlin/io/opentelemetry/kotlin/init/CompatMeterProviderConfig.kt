package io.opentelemetry.kotlin.init

import io.opentelemetry.kotlin.COMPAT_DEFAULT_TIMEOUT_MS
import io.opentelemetry.kotlin.Clock
import io.opentelemetry.kotlin.ExperimentalApi
import io.opentelemetry.kotlin.aliases.OtelJavaPeriodicMetricReader
import io.opentelemetry.kotlin.aliases.OtelJavaResource
import io.opentelemetry.kotlin.aliases.OtelJavaSdkMeterProvider
import io.opentelemetry.kotlin.aliases.OtelJavaSdkMeterProviderBuilder
import io.opentelemetry.kotlin.attributes.AttributesMutator
import io.opentelemetry.kotlin.attributes.CompatAttributesModel
import io.opentelemetry.kotlin.attributes.attrsFromMap
import io.opentelemetry.kotlin.attributes.setAttributeMap
import io.opentelemetry.kotlin.behavior.metrics.MetricReaderBehavior
import io.opentelemetry.kotlin.config.dsl.ExportConfigDslImpl
import io.opentelemetry.kotlin.config.validateOrUseDefault
import io.opentelemetry.kotlin.error.SdkError
import io.opentelemetry.kotlin.error.SdkErrorHandler
import io.opentelemetry.kotlin.error.SdkErrorSeverity
import io.opentelemetry.kotlin.error.reportError
import io.opentelemetry.kotlin.export.BatchTelemetryDefaults
import io.opentelemetry.kotlin.metrics.MeterProvider
import io.opentelemetry.kotlin.metrics.MeterProviderAdapter
import io.opentelemetry.kotlin.metrics.export.MetricExporter
import io.opentelemetry.kotlin.metrics.export.OtelJavaMetricExporterAdapter
import io.opentelemetry.kotlin.metrics.export.stdoutMetricExporter
import io.opentelemetry.kotlin.resource.Resource
import io.opentelemetry.kotlin.resource.ResourceAdapter
import io.opentelemetry.kotlin.semconv.ServiceAttributes
import java.util.concurrent.TimeUnit

@OptIn(ExperimentalApi::class)
internal class CompatMeterProviderConfig(
    private val clock: Clock,
    private val sdkErrorHandler: SdkErrorHandler,
) : MeterProviderConfigDsl {

    private val builder: OtelJavaSdkMeterProviderBuilder = OtelJavaSdkMeterProvider.builder()

    override var serviceName: String? = null
        set(value) {
            field = value
            value?.let { resourceAttrs.setStringAttribute(ServiceAttributes.SERVICE_NAME, it) }
        }

    private val resourceAttrs = CompatAttributesModel()
    private var resourceSchemaUrl: String? = null

    override fun resource(schemaUrl: String?, attributes: AttributesMutator.() -> Unit) {
        resourceSchemaUrl = schemaUrl
        resourceAttrs.apply(attributes)
    }

    override fun resource(map: Map<String, Any>) {
        resourceAttrs.apply { setAttributeMap(map) }
    }

    internal fun applyResolvedReaders(behaviors: List<MetricReaderBehavior>) {
        // shortcut: behavior-based export supports console only; extend when other exporter behaviors exist.
        val exportConfig = ExportConfigDslImpl(clock, sdkErrorHandler)
        for (behavior in behaviors) {
            val periodic = behavior.periodic
            when {
                behavior.pull != null -> {
                    sdkErrorHandler.reportError(
                        SdkError.ApiMisuse(
                            api = "MetricReader",
                            message = "Pull metric readers are not supported by compat yet.",
                            severity = SdkErrorSeverity.WARNING,
                        )
                    )
                }
                periodic?.exporter?.console != null -> {
                    addMetricReader(
                        exporter = exportConfig.stdoutMetricExporter(),
                        intervalMs = periodic.interval ?: 60_000,
                        timeoutMs = periodic.timeout,
                        maxExportBatchSize = periodic.maxExportBatchSize,
                    )
                }
                else -> {
                    sdkErrorHandler.reportError(
                        SdkError.ApiMisuse(
                            api = "MetricReader",
                            message = "No supported periodic metric reader and exporter were configured.",
                            severity = SdkErrorSeverity.WARNING,
                        )
                    )
                }
            }
        }
    }

    /** Callers must supply a separate exporter instance for each reader. */
    internal fun addMetricReader(
        exporter: MetricExporter,
        intervalMs: Long = 60_000,
        timeoutMs: Long? = null,
        maxExportBatchSize: Int? = null,
    ) {
        val interval = validateOrUseDefault(
            sdkErrorHandler = sdkErrorHandler,
            api = "MetricReader",
            configParameterName = "intervalMs",
            value = intervalMs,
            default = 60_000L,
        ) { it > 0 }
        val reader = OtelJavaPeriodicMetricReader.builder(OtelJavaMetricExporterAdapter(exporter, sdkErrorHandler))
            .setInterval(interval, TimeUnit.MILLISECONDS)
        timeoutMs?.let { timeout ->
            val validated = validateOrUseDefault(
                sdkErrorHandler = sdkErrorHandler,
                api = "MetricReader",
                configParameterName = "timeoutMs",
                value = timeout,
                default = BatchTelemetryDefaults.EXPORT_TIMEOUT_MS,
            ) { it >= 0 }
            reader.setExporterTimeout(validated, TimeUnit.MILLISECONDS)
        }
        maxExportBatchSize?.let { size ->
            // Leaving the setting unset preserves the Java reader's unbounded default.
            val validated = validateOrUseDefault<Int?>(
                sdkErrorHandler = sdkErrorHandler,
                api = "MetricReader",
                configParameterName = "maxExportBatchSize",
                value = size,
                default = null,
            ) { it != null && it > 0 }
            validated?.let(reader::setMaxExportBatchSize)
        }
        builder.registerMetricReader(reader.build())
    }

    fun build(
        clock: Clock,
        baseResource: Resource = ResourceAdapter(OtelJavaResource.builder().build()),
        timeoutMs: Long = COMPAT_DEFAULT_TIMEOUT_MS,
    ): MeterProvider {
        val resource = ResourceAdapter(
            OtelJavaResource.create(resourceAttrs.otelJavaAttributes(), resourceSchemaUrl)
        )
        val merged = baseResource.merge(resource)
        if (merged.attributes.isNotEmpty() || merged.schemaUrl != null) {
            val attrs = attrsFromMap(merged.attributes)
            builder.setResource(OtelJavaResource.create(attrs, merged.schemaUrl))
        }
        builder.setClock(clock.toOtelJavaClock())
        return MeterProviderAdapter(builder.build(), sdkErrorHandler, timeoutMs)
    }
}
