package io.opentelemetry.kotlin.metrics.aggregation

import io.opentelemetry.kotlin.attributes.AttributesModel
import io.opentelemetry.kotlin.metrics.data.LongPointImpl
import io.opentelemetry.kotlin.metrics.data.PointData

internal class LongLastValueAggregator : Aggregator {
    private var value: Long = 0
    private var hasMeasurement: Boolean = false

    override fun recordLong(value: Long) {
        this.value = value
        hasMeasurement = true
    }

    override fun recordDouble(value: Double) {
        if (value.isFinite()) {
            recordLong(value.toLong())
        }
    }

    override fun collect(
        attributes: AttributesModel,
        startEpochNanos: Long,
        epochNanos: Long,
    ): PointData? = if (hasMeasurement) {
        LongPointImpl(value, attributes.attributes, startEpochNanos, epochNanos)
    } else {
        null
    }

    override fun reset() {
        value = 0
        hasMeasurement = false
    }
}
