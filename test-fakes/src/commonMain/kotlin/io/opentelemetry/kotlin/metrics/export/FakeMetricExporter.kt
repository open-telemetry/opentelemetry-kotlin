package io.opentelemetry.kotlin.metrics.export

import io.opentelemetry.kotlin.export.OperationResultCode
import io.opentelemetry.kotlin.metrics.data.MetricData

/**
 * A [MetricExporter] that records how it was called. [exportCalls] holds the list references that
 * were passed in, not copies of their elements. If [events] is supplied, each call also appends
 * "[id]:export", "[id]:forceFlush" or "[id]:shutdown" to it, which lets tests observe call order
 * across several exporters.
 */
class FakeMetricExporter(
    val id: String = "exporter",
    val events: MutableList<String>? = null,
    val exportReturnValue: suspend (List<MetricData>) -> OperationResultCode = { OperationResultCode.Success },
    val forceFlushReturnValue: suspend () -> OperationResultCode = { OperationResultCode.Success },
    val shutdownReturnValue: suspend () -> OperationResultCode = { OperationResultCode.Success },
) : MetricExporter {

    val exportCalls = mutableListOf<List<MetricData>>()
    var forceFlushCalls = 0
        private set
    var shutdownCalls = 0
        private set

    override suspend fun export(telemetry: List<MetricData>): OperationResultCode {
        events?.add("$id:export")
        exportCalls += telemetry
        return exportReturnValue(telemetry)
    }

    override suspend fun forceFlush(): OperationResultCode {
        events?.add("$id:forceFlush")
        forceFlushCalls++
        return forceFlushReturnValue()
    }

    override suspend fun shutdown(): OperationResultCode {
        events?.add("$id:shutdown")
        shutdownCalls++
        return shutdownReturnValue()
    }
}
