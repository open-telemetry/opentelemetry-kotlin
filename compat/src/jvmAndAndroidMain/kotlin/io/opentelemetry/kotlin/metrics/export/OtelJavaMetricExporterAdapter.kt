package io.opentelemetry.kotlin.metrics.export

import io.opentelemetry.kotlin.aliases.OtelJavaAggregation
import io.opentelemetry.kotlin.aliases.OtelJavaAggregationTemporality
import io.opentelemetry.kotlin.aliases.OtelJavaCompletableResultCode
import io.opentelemetry.kotlin.aliases.OtelJavaInstrumentType
import io.opentelemetry.kotlin.aliases.OtelJavaMetricData
import io.opentelemetry.kotlin.aliases.OtelJavaMetricExporter
import io.opentelemetry.kotlin.error.SdkErrorHandler
import io.opentelemetry.kotlin.error.guardOrDefault
import io.opentelemetry.kotlin.export.telemetryExceptionHandler
import io.opentelemetry.kotlin.launchAsCompletableResultCode
import io.opentelemetry.kotlin.metrics.data.MetricDataAdapter
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel

internal class OtelJavaMetricExporterAdapter(
    private val impl: MetricExporter,
    private val sdkErrorHandler: SdkErrorHandler,
) : OtelJavaMetricExporter {

    private val scope by lazy {
        CoroutineScope(SupervisorJob() + Dispatchers.Default + telemetryExceptionHandler("MetricExporter", sdkErrorHandler))
    }

    override fun export(metrics: MutableCollection<OtelJavaMetricData>): OtelJavaCompletableResultCode =
        scope.launchAsCompletableResultCode(sdkErrorHandler, "MetricExporter.export") {
            impl.export(metrics.mapNotNull { MetricDataAdapter.create(it, sdkErrorHandler) })
        }

    override fun flush(): OtelJavaCompletableResultCode =
        scope.launchAsCompletableResultCode(sdkErrorHandler, "MetricExporter.forceFlush") {
            impl.forceFlush()
        }

    override fun shutdown(): OtelJavaCompletableResultCode =
        scope.launchAsCompletableResultCode(sdkErrorHandler, "MetricExporter.shutdown") {
            impl.shutdown()
        }.whenComplete { scope.cancel() }

    override fun getAggregationTemporality(instrumentType: OtelJavaInstrumentType): OtelJavaAggregationTemporality =
        sdkErrorHandler.guardOrDefault(OtelJavaAggregationTemporality.CUMULATIVE, "MetricExporter.aggregationTemporality failed") {
            impl.aggregationTemporality(instrumentType.toOtelKotlinInstrumentKind()).toOtelJavaAggregationTemporality()
        }

    override fun getDefaultAggregation(instrumentType: OtelJavaInstrumentType): OtelJavaAggregation =
        sdkErrorHandler.guardOrDefault(OtelJavaAggregation.defaultAggregation(), "MetricExporter.defaultAggregation failed") {
            impl.defaultAggregation(instrumentType.toOtelKotlinInstrumentKind()).toOtelJavaAggregation()
        }
}
