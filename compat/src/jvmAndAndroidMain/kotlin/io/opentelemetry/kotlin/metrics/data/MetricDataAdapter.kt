package io.opentelemetry.kotlin.metrics.data

import io.opentelemetry.kotlin.aliases.OtelJavaAggregationTemporality
import io.opentelemetry.kotlin.aliases.OtelJavaMetricData
import io.opentelemetry.kotlin.aliases.OtelJavaMetricDataType
import io.opentelemetry.kotlin.error.SdkError
import io.opentelemetry.kotlin.error.SdkErrorHandler
import io.opentelemetry.kotlin.error.SdkErrorSeverity
import io.opentelemetry.kotlin.error.reportError
import io.opentelemetry.kotlin.resource.ResourceAdapter
import io.opentelemetry.kotlin.scope.toOtelKotlinInstrumentationScopeInfo

internal class MetricDataAdapter private constructor(
    val impl: OtelJavaMetricData,
    override val data: Data<PointData>,
) : MetricData {
    override val resource = ResourceAdapter(impl.resource)
    override val instrumentationScopeInfo = impl.instrumentationScopeInfo.toOtelKotlinInstrumentationScopeInfo()
    override val name: String = impl.name
    override val description: String = impl.description
    override val unit: String = impl.unit

    companion object {
        fun create(impl: OtelJavaMetricData, sdkErrorHandler: SdkErrorHandler): MetricDataAdapter? {
            val data = when (impl.type) {
                OtelJavaMetricDataType.LONG_GAUGE -> {
                    LongGaugeDataAdapter(impl.longGaugeData)
                }
                OtelJavaMetricDataType.DOUBLE_GAUGE -> {
                    DoubleGaugeDataAdapter(impl.doubleGaugeData)
                }
                OtelJavaMetricDataType.LONG_SUM -> {
                    LongSumDataAdapter(impl.longSumData)
                }
                OtelJavaMetricDataType.DOUBLE_SUM -> {
                    DoubleSumDataAdapter(impl.doubleSumData)
                }
                OtelJavaMetricDataType.HISTOGRAM -> {
                    HistogramDataAdapter(impl.histogramData)
                }
                OtelJavaMetricDataType.EXPONENTIAL_HISTOGRAM -> {
                    ExponentialHistogramDataAdapter(impl.exponentialHistogramData)
                }
                OtelJavaMetricDataType.SUMMARY -> {
                    sdkErrorHandler.reportError(
                        SdkError.ApiMisuse(
                            api = "MetricDataAdapter",
                            message = "Summary metrics are not supported by opentelemetry-kotlin; dropping metric.",
                            severity = SdkErrorSeverity.WARNING,
                        )
                    )
                    return null
                }
            }
            return MetricDataAdapter(impl, data)
        }
    }
}

internal fun OtelJavaAggregationTemporality.toOtelKotlinAggregationTemporality(): AggregationTemporality = when (this) {
    OtelJavaAggregationTemporality.DELTA -> AggregationTemporality.DELTA
    OtelJavaAggregationTemporality.CUMULATIVE -> AggregationTemporality.CUMULATIVE
}
