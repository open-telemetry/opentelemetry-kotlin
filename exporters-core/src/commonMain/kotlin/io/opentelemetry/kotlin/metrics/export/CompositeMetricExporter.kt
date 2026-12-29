package io.opentelemetry.kotlin.metrics.export

import io.opentelemetry.kotlin.error.GuardedSdkErrorHandler
import io.opentelemetry.kotlin.error.SdkError
import io.opentelemetry.kotlin.error.SdkErrorHandler
import io.opentelemetry.kotlin.error.SdkErrorSeverity
import io.opentelemetry.kotlin.export.OperationResultCode
import io.opentelemetry.kotlin.export.batchExportOperationSuspend
import io.opentelemetry.kotlin.metrics.data.AggregationTemporality
import io.opentelemetry.kotlin.metrics.data.MetricData
import io.opentelemetry.kotlin.metrics.instrument.InstrumentKind
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * Delegates to several [MetricExporter]s, calling them one after another in the order given. Each
 * one is guarded by a [GuardedMetricExporter] (a nested composite already is), and every one is
 * called even if an earlier one fails or times out. An operation succeeds only if every exporter
 * succeeds, and returns [OperationResultCode.Timeout] if any of them timed out.
 *
 * Because the exporters run in turn, each with its own bound, a call can take as long as the sum of
 * their bounds. If the caller's job is cancelled part way through, the exporters after that point
 * are not called. If the caller's own timeout expires instead, the exporters after that point are
 * still called, because the timeout helper shared with the span and log paths treats it as a
 * timeout result. An exporter that appears more than once in the list is only used once; one that is
 * also inside a nested composite is not detected.
 *
 * Once [shutdown] has been called, even if it was cancelled part way through, [export] returns
 * [OperationResultCode.Failure] and [forceFlush] returns [OperationResultCode.Success], without
 * reaching any exporter. Calling [shutdown] again shuts down the exporters not yet reached.
 */
internal class CompositeMetricExporter(
    exporters: List<MetricExporter>,
    private val sdkErrorHandler: SdkErrorHandler,
) : MetricExporter {

    private val guardedExporters = exporters
        .filterIndexed { index, exporter -> exporters.indexOfFirst { it === exporter } == index }
        .map { guard(it) }

    // Set before shutdown fans out, so a shutdown cancelled part way through still stops exports
    // reaching the exporters it did not get to.
    private val closed = MutableStateFlow(false)

    init {
        if (guardedExporters.size > 1) {
            validateSelectorAgreement()
        }
    }

    override suspend fun export(telemetry: List<MetricData>): OperationResultCode {
        if (closed.value) {
            return OperationResultCode.Failure
        }
        return batchExportOperationSuspend(guardedExporters, sdkErrorHandler) {
            it.export(telemetry)
        }
    }

    override suspend fun forceFlush(): OperationResultCode {
        if (closed.value) {
            return OperationResultCode.Success
        }
        return batchExportOperationSuspend(guardedExporters, sdkErrorHandler) {
            it.forceFlush()
        }
    }

    // Always fans out, so a shutdown that was cancelled can be called again to finish the job. Each
    // guard shuts its exporter down only once.
    override suspend fun shutdown(): OperationResultCode {
        closed.value = true
        return batchExportOperationSuspend(guardedExporters, sdkErrorHandler) {
            it.shutdown()
        }
    }

    override fun aggregationTemporality(instrumentKind: InstrumentKind): AggregationTemporality =
        guardedExporters.firstOrNull()?.aggregationTemporality(instrumentKind)
            ?: AggregationTemporality.CUMULATIVE

    override fun defaultAggregation(instrumentKind: InstrumentKind): DefaultAggregation =
        guardedExporters.firstOrNull()?.defaultAggregation(instrumentKind)
            ?: DefaultAggregation.DEFAULT

    private fun validateSelectorAgreement() {
        val guardedErrorHandler = GuardedSdkErrorHandler(sdkErrorHandler)
        for (kind in InstrumentKind.entries) {
            val temporalities = guardedExporters.map { it.aggregationTemporality(kind) }.distinct()
            if (temporalities.size > 1) {
                guardedErrorHandler.onError(
                    SdkError.ApiMisuse(
                        api = "CompositeMetricExporter",
                        message = "Conflicting aggregationTemporality for $kind across delegates: $temporalities",
                        severity = SdkErrorSeverity.WARNING,
                    )
                )
            }
            val aggregations = guardedExporters.map { it.defaultAggregation(kind) }.distinct()
            if (aggregations.size > 1) {
                guardedErrorHandler.onError(
                    SdkError.ApiMisuse(
                        api = "CompositeMetricExporter",
                        message = "Conflicting defaultAggregation for $kind across delegates: $aggregations",
                        severity = SdkErrorSeverity.WARNING,
                    )
                )
            }
        }
    }

    private fun guard(exporter: MetricExporter): MetricExporter =
        when (exporter) {
            is GuardedMetricExporter, is CompositeMetricExporter -> exporter
            else -> GuardedMetricExporter(exporter, sdkErrorHandler)
        }
}
