package io.opentelemetry.kotlin.metrics.aggregation

import io.opentelemetry.kotlin.attributes.AttributesModel
import io.opentelemetry.kotlin.metrics.data.HistogramPointImpl
import io.opentelemetry.kotlin.metrics.data.PointData

internal class ExplicitHistogramAggregator(
    boundaries: List<Double>,
    private val recordMinMax: Boolean,
    private val recordSum: Boolean,
) : Aggregator {
    private val boundaries: List<Double> = boundaries.toList()
    private val counts: LongArray = LongArray(this.boundaries.size + 1)
    private var count: Long = 0
    private var sum: Double = 0.0
    private var min: Double = Double.POSITIVE_INFINITY
    private var max: Double = Double.NEGATIVE_INFINITY

    override fun recordLong(value: Long) = recordDouble(value.toDouble())

    override fun recordDouble(value: Double) {
        if (!value.isFinite()) {
            return
        }
        val bucket = boundaries.indexOfFirst { value <= it }.let {
            if (it == -1) {
                boundaries.size
            } else {
                it
            }
        }
        counts[bucket]++
        count++
        if (recordSum) {
            sum += value
        }
        if (recordMinMax) {
            min = minOf(min, value)
            max = maxOf(max, value)
        }
    }

    override fun collect(
        attributes: AttributesModel,
        startEpochNanos: Long,
        epochNanos: Long,
    ): PointData? = if (count == 0L) {
        null
    } else {
        HistogramPointImpl(
            count = count,
            sum = if (recordSum) {
                sum
            } else {
                null
            },
            min = if (recordMinMax) {
                min
            } else {
                null
            },
            max = if (recordMinMax) {
                max
            } else {
                null
            },
            boundaries = boundaries,
            counts = counts.toList(),
            attributes = attributes.attributes,
            startEpochNanos = startEpochNanos,
            epochNanos = epochNanos,
        )
    }

    override fun reset() {
        counts.fill(0)
        count = 0
        sum = 0.0
        min = Double.POSITIVE_INFINITY
        max = Double.NEGATIVE_INFINITY
    }
}
