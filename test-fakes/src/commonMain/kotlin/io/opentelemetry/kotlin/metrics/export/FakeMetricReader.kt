package io.opentelemetry.kotlin.metrics.export

import io.opentelemetry.kotlin.AtomicReference
import io.opentelemetry.kotlin.export.OperationResultCode
import io.opentelemetry.kotlin.metrics.data.AggregationTemporality
import io.opentelemetry.kotlin.metrics.instrument.InstrumentKind

class FakeMetricReader : MetricReader {
    private val current = AtomicReference<MetricCollectionRegistration?>(null)
    val registration: MetricCollectionRegistration?
        get() = current.get()

    var forceFlushCalls = 0
        private set
    var shutdownCalls = 0
        private set

    override fun register(registration: MetricCollectionRegistration): Boolean =
        current.compareAndSet(null, registration)

    override fun aggregationTemporality(instrumentKind: InstrumentKind): AggregationTemporality =
        AggregationTemporality.CUMULATIVE

    override fun defaultAggregation(instrumentKind: InstrumentKind): DefaultAggregation =
        DefaultAggregation.DEFAULT

    override suspend fun forceFlush(): OperationResultCode {
        forceFlushCalls++
        return OperationResultCode.Success
    }

    override suspend fun shutdown(): OperationResultCode {
        shutdownCalls++
        return OperationResultCode.Success
    }
}
