package io.opentelemetry.kotlin.metrics.export

import io.opentelemetry.kotlin.export.MutableShutdownState
import io.opentelemetry.kotlin.export.OperationResultCode
import io.opentelemetry.kotlin.metrics.data.AggregationTemporality
import io.opentelemetry.kotlin.metrics.data.MetricData
import io.opentelemetry.kotlin.metrics.instrument.InstrumentKind
import io.opentelemetry.kotlin.threadSafeList

internal class InMemoryMetricExporterImpl(
    private val aggregationTemporality: (InstrumentKind) -> AggregationTemporality = {
        AggregationTemporality.CUMULATIVE
    },
    private val defaultAggregation: (InstrumentKind) -> DefaultAggregation = {
        DefaultAggregation.DEFAULT
    },
) : InMemoryMetricExporter {

    private val impl = threadSafeList<MetricData>()
    private val shutdownState = MutableShutdownState()

    override val exportedMetrics: List<MetricData>
        get() = impl.iterator().asSequence().toList()

    override fun reset() {
        impl.clear()
    }

    override fun aggregationTemporality(instrumentKind: InstrumentKind): AggregationTemporality =
        aggregationTemporality.invoke(instrumentKind)

    override fun defaultAggregation(instrumentKind: InstrumentKind): DefaultAggregation =
        defaultAggregation.invoke(instrumentKind)

    override suspend fun export(telemetry: List<MetricData>): OperationResultCode =
        shutdownState.ifActive {
            impl += telemetry
            OperationResultCode.Success
        }

    override suspend fun forceFlush(): OperationResultCode = OperationResultCode.Success

    override suspend fun shutdown(): OperationResultCode =
        shutdownState.shutdown {
            OperationResultCode.Success
        }
}
