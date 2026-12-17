package io.opentelemetry.kotlin.metrics.export

import io.opentelemetry.kotlin.error.SdkErrorHandler
import io.opentelemetry.kotlin.error.guardOrDefault
import io.opentelemetry.kotlin.export.BatchTelemetryDefaults
import io.opentelemetry.kotlin.export.OperationResultCode
import io.opentelemetry.kotlin.export.guardExporterCode
import io.opentelemetry.kotlin.export.runWithTimeout
import io.opentelemetry.kotlin.metrics.data.AggregationTemporality
import io.opentelemetry.kotlin.metrics.data.MetricData
import io.opentelemetry.kotlin.metrics.instrument.InstrumentKind
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * Protects the SDK from a user-supplied [MetricExporter]. Anything the exporter throws is reported
 * to the [SdkErrorHandler] and turned into [OperationResultCode.Failure].
 *
 * Calls are bounded by a timeout ([exportTimeoutMs], 30s by default, for [export] and 5s for
 * [forceFlush] and [shutdown]), which returns [OperationResultCode.Timeout]. The export bound is a
 * parameter so that whatever drives the exporter, such as a periodic reader, can pass its own
 * configured export timeout. A timeout is returned but not reported to the [SdkErrorHandler], like
 * the span and log paths. The timeout works by cancelling the coroutine, so it can only interrupt
 * an exporter that suspends or checks for cancellation.
 *
 * Once [shutdown] has been called, [export] returns [OperationResultCode.Failure] without calling
 * the exporter, and [forceFlush] and further calls to [shutdown] return [OperationResultCode.Success]
 * without calling it, as in opentelemetry-java.
 *
 * This class does not serialise calls. As in the other SDKs, whatever drives the exporter, such as
 * a periodic reader, must not run [export] at the same time as another [export] or as [shutdown].
 *
 * https://opentelemetry.io/docs/specs/otel/metrics/sdk/#metricexporter
 */
internal class GuardedMetricExporter(
    private val delegate: MetricExporter,
    private val sdkErrorHandler: SdkErrorHandler,
    private val exportTimeoutMs: Long = BatchTelemetryDefaults.EXPORT_TIMEOUT_MS,
) : MetricExporter {

    private val closed = MutableStateFlow(false)

    override suspend fun export(telemetry: List<MetricData>): OperationResultCode {
        if (closed.value) {
            return OperationResultCode.Failure
        }
        return sdkErrorHandler.guardExporterCode("Metric export failed") {
            runWithTimeout(exportTimeoutMs) { delegate.export(telemetry) }
        }
    }

    override suspend fun forceFlush(): OperationResultCode {
        if (closed.value) {
            return OperationResultCode.Success
        }
        return sdkErrorHandler.guardExporterCode("Metric exporter forceFlush failed") {
            runWithTimeout(BatchTelemetryDefaults.FORCE_FLUSH_TIMEOUT_MS) { delegate.forceFlush() }
        }
    }

    override suspend fun shutdown(): OperationResultCode {
        if (!closed.compareAndSet(expect = false, update = true)) {
            return OperationResultCode.Success
        }
        return sdkErrorHandler.guardExporterCode("Metric exporter shutdown failed") {
            runWithTimeout(BatchTelemetryDefaults.SHUTDOWN_TIMEOUT_MS) { delegate.shutdown() }
        }
    }

    override fun aggregationTemporality(instrumentKind: InstrumentKind): AggregationTemporality =
        sdkErrorHandler.guardOrDefault(
            AggregationTemporality.CUMULATIVE,
            "Metric exporter aggregationTemporality failed",
        ) {
            delegate.aggregationTemporality(instrumentKind)
        }

    override fun defaultAggregation(instrumentKind: InstrumentKind): DefaultAggregation =
        sdkErrorHandler.guardOrDefault(
            DefaultAggregation.DEFAULT,
            "Metric exporter defaultAggregation failed",
        ) {
            delegate.defaultAggregation(instrumentKind)
        }
}
