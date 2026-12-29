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
import io.opentelemetry.kotlin.metrics.ExemplarFilter
import io.opentelemetry.kotlin.metrics.MeterProvider
import io.opentelemetry.kotlin.metrics.MeterProviderAdapter
import io.opentelemetry.kotlin.metrics.export.MetricExporter
import io.opentelemetry.kotlin.metrics.export.MetricReader
import io.opentelemetry.kotlin.metrics.export.OtelJavaMetricExporterAdapter
import io.opentelemetry.kotlin.metrics.export.stdoutMetricExporter
import io.opentelemetry.kotlin.metrics.ext.toOtelJavaExemplarFilter
import io.opentelemetry.kotlin.resource.Resource
import io.opentelemetry.kotlin.resource.ResourceAdapter
import io.opentelemetry.kotlin.semconv.ServiceAttributes
import java.util.concurrent.TimeUnit

private const val DEFAULT_EXPORT_INTERVAL_MS = 60_000L

// https://opentelemetry.io/docs/specs/otel/metrics/sdk_exporters/stdout/
private const val CONSOLE_EXPORT_INTERVAL_MS = 10_000L
private const val METRIC_READER_API = "MetricReader"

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

    private var configuredExemplarFilter: ExemplarFilter? = null

    override var exemplarFilter: ExemplarFilter
        get() = configuredExemplarFilter ?: ExemplarFilter.TRACE_BASED
        set(value) {
            configuredExemplarFilter = value
        }

    internal fun applyResolvedExemplarFilter(behavior: ExemplarFilter?) {
        if (configuredExemplarFilter == null) {
            configuredExemplarFilter = behavior
        }
    }

    override fun metricReader(action: ExportConfigDsl.() -> MetricReader) {
        // TODO: Adapt Kotlin MetricReaders to Java MetricReaders and register them with the builder.
        sdkErrorHandler.reportError(
            SdkError.ApiMisuse(
                api = "MeterProviderConfigDsl.metricReader",
                message = "Compat mode does not support custom Kotlin metric readers. Ignoring this reader.",
                severity = SdkErrorSeverity.WARNING,
            )
        )
    }

    override fun view(action: ViewConfigDsl.() -> Unit) {
        // TODO: Adapt Kotlin Views to Java Views and register them with the builder.
        sdkErrorHandler.reportError(
            SdkError.ApiMisuse(
                api = "MeterProviderConfigDsl.view",
                message = "Compat mode does not support Kotlin Views. Ignoring this View.",
                severity = SdkErrorSeverity.WARNING,
            )
        )
    }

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
                            api = METRIC_READER_API,
                            message = "Pull metric readers are not supported by compat yet.",
                            severity = SdkErrorSeverity.WARNING,
                        )
                    )
                }
                periodic?.exporter?.console != null -> {
                    addMetricReader(
                        exporter = exportConfig.stdoutMetricExporter(),
                        intervalMs = periodic.interval ?: CONSOLE_EXPORT_INTERVAL_MS,
                        timeoutMs = periodic.timeout,
                        maxExportBatchSize = periodic.maxExportBatchSize,
                    )
                }
                else -> {
                    sdkErrorHandler.reportError(
                        SdkError.ApiMisuse(
                            api = METRIC_READER_API,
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
        intervalMs: Long = DEFAULT_EXPORT_INTERVAL_MS,
        timeoutMs: Long? = null,
        maxExportBatchSize: Int? = null,
    ) {
        val interval = validateOrUseDefault(
            sdkErrorHandler = sdkErrorHandler,
            api = METRIC_READER_API,
            configParameterName = "intervalMs",
            value = intervalMs,
            default = DEFAULT_EXPORT_INTERVAL_MS,
        ) { it > 0 }
        val reader = OtelJavaPeriodicMetricReader.builder(OtelJavaMetricExporterAdapter(exporter, sdkErrorHandler))
            .setInterval(interval, TimeUnit.MILLISECONDS)
        val timeout = validateOrUseDefault(
            sdkErrorHandler = sdkErrorHandler,
            api = METRIC_READER_API,
            configParameterName = "timeoutMs",
            value = timeoutMs ?: BatchTelemetryDefaults.EXPORT_TIMEOUT_MS,
            default = BatchTelemetryDefaults.EXPORT_TIMEOUT_MS,
        ) { it >= 0 }
        reader.setExporterTimeout(timeout, TimeUnit.MILLISECONDS)
        maxExportBatchSize?.let { size ->
            // Leaving the setting unset preserves the Java reader's unbounded default.
            val validated = validateOrUseDefault<Int?>(
                sdkErrorHandler = sdkErrorHandler,
                api = METRIC_READER_API,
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
        builder.setExemplarFilter(exemplarFilter.toOtelJavaExemplarFilter())
        return MeterProviderAdapter(builder.build(), sdkErrorHandler, timeoutMs)
    }
}
