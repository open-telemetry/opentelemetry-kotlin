package io.opentelemetry.kotlin.metrics.export

import io.opentelemetry.kotlin.ExperimentalApi
import io.opentelemetry.kotlin.error.SdkErrorHandler
import io.opentelemetry.kotlin.error.guardOrDefault
import io.opentelemetry.kotlin.export.OperationResultCode
import io.opentelemetry.kotlin.export.OtlpClient
import io.opentelemetry.kotlin.export.TelemetryExporter
import io.opentelemetry.kotlin.ioDispatcher
import io.opentelemetry.kotlin.metrics.data.AggregationTemporality
import io.opentelemetry.kotlin.metrics.data.MetricData
import io.opentelemetry.kotlin.metrics.instrument.InstrumentKind
import kotlin.coroutines.CoroutineContext
import kotlin.time.TimeSource

@OptIn(ExperimentalApi::class)
internal class OtlpHttpMetricExporter(
    private val otlpClient: OtlpClient,
    maxConcurrentRequests: Int,
    private val temporalityPreference: OtlpMetricTemporalityPreference,
    private val defaultHistogramAggregation: OtlpDefaultHistogramAggregation,
    private val defaultAggregationOverride: ((InstrumentKind) -> DefaultAggregation)?,
    initialDelayMs: Long,
    maxAttemptIntervalMs: Long,
    maxAttempts: Int,
    private val sdkErrorHandler: SdkErrorHandler,
    coroutineContext: CoroutineContext = ioDispatcher,
    timeSource: TimeSource.WithComparableMarks = TimeSource.Monotonic,
) : MetricExporter {

    private val exporter = TelemetryExporter(
        initialDelayMs,
        maxAttemptIntervalMs,
        maxAttempts,
        sdkErrorHandler,
        coroutineContext,
        timeSource,
        workerCount = maxConcurrentRequests,
    ) {
        otlpClient.exportMetrics(it)
    }

    override suspend fun export(telemetry: List<MetricData>): OperationResultCode =
        exporter.export(telemetry)

    override suspend fun forceFlush(): OperationResultCode = exporter.forceFlush()

    override suspend fun shutdown(): OperationResultCode = try {
        exporter.shutdown()
    } finally {
        otlpClient.release()
    }

    override fun aggregationTemporality(instrumentKind: InstrumentKind): AggregationTemporality =
        temporalityPreference.aggregationTemporality(instrumentKind)

    override fun defaultAggregation(instrumentKind: InstrumentKind): DefaultAggregation {
        defaultAggregationOverride?.let { override ->
            return sdkErrorHandler.guardOrDefault(
                DefaultAggregation.DEFAULT,
                "Failed to resolve default aggregation",
            ) {
                override(instrumentKind)
            }
        }
        return when (instrumentKind) {
            InstrumentKind.HISTOGRAM -> when (defaultHistogramAggregation) {
                OtlpDefaultHistogramAggregation.EXPLICIT_BUCKET_HISTOGRAM ->
                    DefaultAggregation.EXPLICIT_BUCKET_HISTOGRAM
                OtlpDefaultHistogramAggregation.BASE2_EXPONENTIAL_BUCKET_HISTOGRAM ->
                    DefaultAggregation.BASE2_EXPONENTIAL_BUCKET_HISTOGRAM
            }
            InstrumentKind.COUNTER,
            InstrumentKind.UP_DOWN_COUNTER,
            InstrumentKind.GAUGE,
            InstrumentKind.OBSERVABLE_COUNTER,
            InstrumentKind.OBSERVABLE_UP_DOWN_COUNTER,
            InstrumentKind.OBSERVABLE_GAUGE,
            -> DefaultAggregation.DEFAULT
        }
    }
}
