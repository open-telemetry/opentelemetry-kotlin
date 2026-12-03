package io.opentelemetry.kotlin.metrics.export

import io.opentelemetry.kotlin.error.SdkErrorHandler
import io.opentelemetry.kotlin.export.OperationResultCode
import io.opentelemetry.kotlin.export.batchExportOperationSuspend
import io.opentelemetry.kotlin.metrics.data.MetricData
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * Delegates to several [MetricExporter]s, calling them one after another in the order given. Each
 * one is guarded by a [GuardedMetricExporter] (a nested composite is flattened into its exporters), and every one is
 * called even if an earlier one fails or times out. An operation succeeds only if every exporter
 * succeeds, and returns [OperationResultCode.Timeout] if any of them timed out.
 *
 * Because the exporters run in turn, each with its own bound, a call can take as long as the sum of
 * their bounds. If the caller's job is cancelled part way through, the exporters after that point
 * are not called. If the caller's own timeout expires instead, the exporters after that point are
 * still called, because the timeout helper shared with the span and log paths treats it as a
 * timeout result. An exporter that appears more than once is only used once.
 *
 * Once [shutdown] has been called, even if it was cancelled part way through, [export] returns
 * [OperationResultCode.Failure] and [forceFlush] returns [OperationResultCode.Success], without
 * reaching any exporter. Calling [shutdown] again shuts down the exporters not yet reached.
 */
internal class CompositeMetricExporter(
    exporters: List<MetricExporter>,
    private val sdkErrorHandler: SdkErrorHandler,
) : MetricExporter {

    // A nested composite is flattened into its guarded exporters, so an exporter that is given both
    // directly and through a nested composite is still only used once. A raw exporter reuses the
    // guard a nested composite already made for it, whichever comes first, so that guard's state
    // (such as having been shut down) is kept.
    internal val guardedExporters: List<MetricExporter> = run {
        val existing = exporters.flatMap {
            when (it) {
                is CompositeMetricExporter -> it.guardedExporters
                is GuardedMetricExporter -> listOf(it)
                else -> emptyList()
            }
        }
        val all = exporters.flatMap {
            when (it) {
                is CompositeMetricExporter -> it.guardedExporters
                is GuardedMetricExporter -> listOf(it)
                else -> listOf(existing.firstOrNull { guard -> identity(guard) === it } ?: guard(it))
            }
        }
        all.filterIndexed { i, e -> all.indexOfFirst { identity(it) === identity(e) } == i }
    }

    // Set before shutdown fans out, so a shutdown cancelled part way through still stops exports
    // reaching the exporters it did not get to.
    private val closed = MutableStateFlow(false)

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

    private fun identity(exporter: MetricExporter): MetricExporter =
        when (exporter) {
            is GuardedMetricExporter -> exporter.delegate
            else -> exporter
        }

    private fun guard(exporter: MetricExporter): MetricExporter =
        when (exporter) {
            is GuardedMetricExporter -> exporter
            else -> GuardedMetricExporter(exporter, sdkErrorHandler)
        }
}
