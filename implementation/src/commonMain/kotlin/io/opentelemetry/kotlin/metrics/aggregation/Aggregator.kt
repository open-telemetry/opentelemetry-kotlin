package io.opentelemetry.kotlin.metrics.aggregation

import io.opentelemetry.kotlin.attributes.AttributesModel
import io.opentelemetry.kotlin.metrics.data.DoublePointImpl
import io.opentelemetry.kotlin.metrics.data.ExponentialHistogramBucketsImpl
import io.opentelemetry.kotlin.metrics.data.ExponentialHistogramPointImpl
import io.opentelemetry.kotlin.metrics.data.HistogramPointImpl
import io.opentelemetry.kotlin.metrics.data.LongPointImpl
import io.opentelemetry.kotlin.metrics.data.PointData
import io.opentelemetry.kotlin.metrics.instrument.InstrumentValueType
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.log2
import kotlin.math.pow

/**
 * Accumulates measurements for one attribute set and turns them into a metric point when the
 * stream is collected.
 *
 * Non-finite floating-point measurements (`NaN`, `+Infinity`, `-Infinity`) are ignored so they
 * cannot corrupt a sum, bucket count, or min/max. The specification permits SDK-specific handling
 * of numerical limits as long as the SDK does not destabilize the host:
 *
 * https://opentelemetry.io/docs/specs/otel/metrics/sdk/#numerical-limits-handling
 */
internal interface Aggregator {

    fun recordLong(value: Long)

    fun recordDouble(value: Double)

    /** Returns `null` when no measurement has been recorded. */
    fun collect(
        attributes: AttributesModel,
        startEpochNanos: Long,
        epochNanos: Long,
    ): PointData?

    /** Clears accumulated measurements while preserving configuration. */
    fun reset()
}

internal fun Aggregation.newAggregator(
    valueType: InstrumentValueType,
    recordSum: Boolean,
): Aggregator = when (this) {
    Aggregation.Drop -> DropAggregator
    Aggregation.Sum -> if (valueType == InstrumentValueType.LONG) {
        LongSumAggregator()
    } else {
        DoubleSumAggregator()
    }
    Aggregation.LastValue -> if (valueType == InstrumentValueType.LONG) {
        LongLastValueAggregator()
    } else {
        DoubleLastValueAggregator()
    }
    is Aggregation.ExplicitBucketHistogram -> ExplicitHistogramAggregator(
        boundaries = boundaries,
        recordMinMax = recordMinMax,
        recordSum = recordSum,
    )
    is Aggregation.Base2ExponentialBucketHistogram -> ExponentialHistogramAggregator(
        maxSize = maxSize,
        maxScale = maxScale,
        recordMinMax = recordMinMax,
        recordSum = recordSum,
    )
}

private data object DropAggregator : Aggregator {
    override fun recordLong(value: Long) = Unit

    override fun recordDouble(value: Double) = Unit

    override fun collect(
        attributes: AttributesModel,
        startEpochNanos: Long,
        epochNanos: Long,
    ): PointData? = null

    override fun reset() = Unit
}

private class LongSumAggregator : Aggregator {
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

private class DoubleSumAggregator : Aggregator {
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

private class LongLastValueAggregator : Aggregator {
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

private class DoubleLastValueAggregator : Aggregator {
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

private class ExplicitHistogramAggregator(
    private val boundaries: List<Double>,
    private val recordMinMax: Boolean,
    private val recordSum: Boolean,
) : Aggregator {
    private val counts: LongArray = LongArray(boundaries.size + 1)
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

private class ExponentialHistogramAggregator(
    private val maxSize: Int,
    private val maxScale: Int,
    private val recordMinMax: Boolean,
    private val recordSum: Boolean,
) : Aggregator {
    private val positiveBuckets: MutableMap<Int, Long> = mutableMapOf()
    private val negativeBuckets: MutableMap<Int, Long> = mutableMapOf()
    private var scale: Int = maxScale
    private var zeroCount: Long = 0
    private var count: Long = 0
    private var sum: Double = 0.0
    private var min: Double = Double.POSITIVE_INFINITY
    private var max: Double = Double.NEGATIVE_INFINITY

    override fun recordLong(value: Long) = recordDouble(value.toDouble())

    override fun recordDouble(value: Double) {
        if (!value.isFinite()) {
            return
        }
        count++
        if (recordSum) {
            sum += value
        }
        if (recordMinMax) {
            min = minOf(min, value)
            max = maxOf(max, value)
        }
        if (value == 0.0) {
            zeroCount++
            return
        }

        val buckets = if (value > 0) {
            positiveBuckets
        } else {
            negativeBuckets
        }
        val index = bucketIndex(kotlin.math.abs(value), scale)
        buckets[index] = (buckets[index] ?: 0) + 1
        downscaleIfNeeded()
    }

    override fun collect(
        attributes: AttributesModel,
        startEpochNanos: Long,
        epochNanos: Long,
    ): PointData? = if (count == 0L) {
        null
    } else {
        ExponentialHistogramPointImpl(
            scale = scale,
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
            zeroCount = zeroCount,
            zeroThreshold = 0.0,
            positiveBuckets = positiveBuckets.toBuckets(),
            negativeBuckets = negativeBuckets.toBuckets(),
            attributes = attributes.attributes,
            startEpochNanos = startEpochNanos,
            epochNanos = epochNanos,
        )
    }

    override fun reset() {
        positiveBuckets.clear()
        negativeBuckets.clear()
        scale = maxScale
        zeroCount = 0
        count = 0
        sum = 0.0
        min = Double.POSITIVE_INFINITY
        max = Double.NEGATIVE_INFINITY
    }

    /**
     * Bucket `i` at [scale] covers `(base**i, base**(i + 1)]`, where
     * `base = 2 ** (2 ** -scale)`. See
     * https://opentelemetry.io/docs/specs/otel/metrics/data-model/#exponential-buckets
     */
    private fun bucketIndex(value: Double, scale: Int): Int =
        ceil(log2(value) * 2.0.pow(scale)).toInt() - 1

    private fun downscaleIfNeeded() {
        while (
            scale > MIN_SCALE &&
            (positiveBuckets.span() > maxSize || negativeBuckets.span() > maxSize)
        ) {
            scale--
            merge(positiveBuckets)
            merge(negativeBuckets)
        }
    }

    /**
     * Number of dense bucket entries needed to export this range. The specification limits the
     * buckets needed to represent the full input range, not just the occupied buckets, because
     * exported bucket counts are contiguous.
     */
    private fun Map<Int, Long>.span(): Long = if (isEmpty()) {
        0L
    } else {
        keys.max().toLong() - keys.min() + 1
    }

    /**
     * Buckets at scale `s` map to bucket `floor(i / 2)` at scale `s - 1`, so merging preserves
     * every measurement while halving the resolution.
     */
    private fun merge(buckets: MutableMap<Int, Long>) {
        val merged = mutableMapOf<Int, Long>()
        for ((index, bucketCount) in buckets) {
            val mergedIndex = floor(index.toDouble() / 2).toInt()
            merged[mergedIndex] = (merged[mergedIndex] ?: 0) + bucketCount
        }
        buckets.clear()
        buckets.putAll(merged)
    }

    private fun Map<Int, Long>.toBuckets(): ExponentialHistogramBucketsImpl {
        if (isEmpty()) {
            return ExponentialHistogramBucketsImpl(offset = 0, bucketCounts = emptyList())
        }
        val offset = keys.min()
        val last = keys.max()
        val counts = (offset..last).map { get(it) ?: 0L }
        return ExponentialHistogramBucketsImpl(offset, counts)
    }

    private companion object {
        /** Lowest scale the exponential histogram is allowed to reduce to. */
        const val MIN_SCALE: Int = -10
    }
}
