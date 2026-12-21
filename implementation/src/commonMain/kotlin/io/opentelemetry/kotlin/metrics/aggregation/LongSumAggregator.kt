package io.opentelemetry.kotlin.metrics.aggregation

import io.opentelemetry.kotlin.attributes.AttributesModel
import io.opentelemetry.kotlin.metrics.data.LongPointImpl
import io.opentelemetry.kotlin.metrics.data.PointData

internal class LongSumAggregator : Aggregator {
    private var sum: Long = 0
    private var hasMeasurements: Boolean = false

    override fun recordLong(value: Long) {
        sum += value
        hasMeasurements = true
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
    ): PointData? = if (hasMeasurements) {
        LongPointImpl(sum, attributes.attributes, startEpochNanos, epochNanos)
    } else {
        null
    }

    override fun reset() {
        sum = 0
        hasMeasurements = false
    }
}
