package io.opentelemetry.kotlin.metrics.aggregation

import io.opentelemetry.kotlin.attributes.AttributesModel
import io.opentelemetry.kotlin.metrics.data.DoublePointImpl
import io.opentelemetry.kotlin.metrics.data.PointData

internal class DoubleSumAggregator : Aggregator {
    private var sum: Double = 0.0
    private var hasMeasurements: Boolean = false

    override fun recordLong(value: Long) {
        recordDouble(value.toDouble())
    }

    override fun recordDouble(value: Double) {
        if (value.isFinite()) {
            sum += value
            hasMeasurements = true
        }
    }

    override fun collect(
        attributes: AttributesModel,
        startEpochNanos: Long,
        epochNanos: Long,
    ): PointData? = if (hasMeasurements) {
        DoublePointImpl(sum, attributes.attributes, startEpochNanos, epochNanos)
    } else {
        null
    }

    override fun reset() {
        sum = 0.0
        hasMeasurements = false
    }
}
