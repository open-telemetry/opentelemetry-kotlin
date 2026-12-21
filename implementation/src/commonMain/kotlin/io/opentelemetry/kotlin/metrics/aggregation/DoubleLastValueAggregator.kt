package io.opentelemetry.kotlin.metrics.aggregation

import io.opentelemetry.kotlin.attributes.AttributesModel
import io.opentelemetry.kotlin.metrics.data.DoublePointImpl
import io.opentelemetry.kotlin.metrics.data.PointData

internal class DoubleLastValueAggregator : Aggregator {
    private var value: Double = 0.0
    private var hasMeasurement: Boolean = false

    override fun recordLong(value: Long) {
        recordDouble(value.toDouble())
    }

    override fun recordDouble(value: Double) {
        if (value.isFinite()) {
            this.value = value
            hasMeasurement = true
        }
    }

    override fun collect(
        attributes: AttributesModel,
        startEpochNanos: Long,
        epochNanos: Long,
    ): PointData? = if (hasMeasurement) {
        DoublePointImpl(value, attributes.attributes, startEpochNanos, epochNanos)
    } else {
        null
    }

    override fun reset() {
        value = 0.0
        hasMeasurement = false
    }
}
