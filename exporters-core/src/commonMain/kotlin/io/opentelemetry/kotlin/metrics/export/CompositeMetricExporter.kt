package io.opentelemetry.kotlin.metrics.export

import io.opentelemetry.kotlin.error.SdkErrorHandler
import io.opentelemetry.kotlin.export.OperationResultCode
import io.opentelemetry.kotlin.export.batchExportOperationSuspend
import io.opentelemetry.kotlin.metrics.data.MetricData
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * Delegates to several [MetricExporter]s, calling them one after another in the order given. Each
 * one is guarded by a [GuardedMetricExporter] (a nested composite is flattened into its exporters, which still
 * stop being reached once that nested composite has been shut down), and every one is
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

    /**
     * A guarded exporter and the nested composites it was reached through. Once any of them has
     * been shut down, [export] and [forceFlush] no longer reach it, even if that shutdown was
     * cancelled before it got to this exporter.
     */
    internal class Slot(val guard: GuardedMetricExporter, val gates: List<CompositeMetricExporter>) {
        val open: Boolean get() = gates.none { it.closed.value }
    }

    // A nested composite is flattened into its slots, so an exporter that is given both directly
    // and through a nested composite is still only used once. A raw exporter reuses the guard a
    // nested composite already made for it, whichever comes first, so that guard's state (such as
    // having been shut down) is kept. An exporter that is also given directly is not gated by the
    // nested composite.
    internal val slots: List<Slot> = run {
        val existing = exporters.flatMap {
            when (it) {
                is CompositeMetricExporter -> it.slots.map { slot -> slot.guard }
                is GuardedMetricExporter -> listOf(it)
                else -> emptyList()
            }
        }
        val all = exporters.flatMap {
            when (it) {
                is CompositeMetricExporter -> it.slots.map { s -> Slot(s.guard, listOf(it) + s.gates) }
                is GuardedMetricExporter -> listOf(Slot(it, emptyList()))
                else -> listOf(Slot(guardFor(it, existing), emptyList()))
            }
        }
        all.filterIndexed { i, slot ->
            all.indexOfFirst { it.guard.delegate === slot.guard.delegate } == i
        }.map { first ->
            val ungated = all.firstOrNull { it.guard === first.guard && it.gates.isEmpty() }
            ungated ?: first
        }
    }

    // Set before shutdown fans out, so a shutdown cancelled part way through still stops exports
    // reaching the exporters it did not get to.
    private val closed = MutableStateFlow(false)

    override suspend fun export(telemetry: List<MetricData>): OperationResultCode {
        if (closed.value) {
            return OperationResultCode.Failure
        }
        return batchExportOperationSuspend(slots, sdkErrorHandler) {
            when {
                it.open -> it.guard.export(telemetry)
                else -> OperationResultCode.Failure
            }
        }
    }

    override suspend fun forceFlush(): OperationResultCode {
        if (closed.value) {
            return OperationResultCode.Success
        }
        return batchExportOperationSuspend(slots, sdkErrorHandler) {
            when {
                it.open -> it.guard.forceFlush()
                else -> OperationResultCode.Success
            }
        }
    }

    // Always fans out, so a shutdown that was cancelled can be called again to finish the job. Each
    // guard shuts its exporter down only once.
    override suspend fun shutdown(): OperationResultCode {
        closed.value = true
        return batchExportOperationSuspend(slots, sdkErrorHandler) {
            it.guard.shutdown()
        }
    }

    private fun guardFor(
        exporter: MetricExporter,
        existing: List<GuardedMetricExporter>,
    ): GuardedMetricExporter =
        existing.firstOrNull { it.delegate === exporter }
            ?: GuardedMetricExporter(exporter, sdkErrorHandler)
}
