package io.opentelemetry.kotlin.metrics.aggregation

import io.opentelemetry.kotlin.attributes.AttributesModel
import io.opentelemetry.kotlin.metrics.data.ExponentialHistogramBucketsImpl
import io.opentelemetry.kotlin.metrics.data.ExponentialHistogramPointImpl
import io.opentelemetry.kotlin.metrics.data.PointData
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.log2

internal class ExponentialHistogramAggregator(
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
        val existing = buckets[index]
        buckets[index] = (existing ?: 0) + 1
        if (existing == null) {
            downscaleIfNeeded()
        }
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
    private fun bucketIndex(value: Double, scale: Int): Int {
        val (exponent, significand) = decompose(value)
        if (scale > 0) {
            val bucketsPerOctave = 1 shl scale
            val subBucket = if (significand == 1.0) {
                0
            } else {
                ceil(log2(significand) * bucketsPerOctave)
                    .toInt()
                    .coerceIn(1, bucketsPerOctave)
            }
            return (exponent.toLong() * bucketsPerOctave + subBucket - 1).toInt()
        }
        val bucketsPerOctave = 1 shl -scale
        val bucket = if (significand == 1.0) {
            ceilDiv(exponent, bucketsPerOctave)
        } else {
            floorDiv(exponent, bucketsPerOctave) + 1
        }
        return bucket - 1
    }

    /** Splits a positive finite value into `significand * 2**exponent` with significand in [1, 2). */
    private fun decompose(value: Double): Pair<Int, Double> {
        val bits = value.toRawBits()
        val rawExponent = ((bits ushr EXPONENT_SHIFT) and EXPONENT_MASK).toInt()
        val fractionBits = bits and FRACTION_MASK
        if (rawExponent == 0) {
            var fraction = fractionBits
            var shifts = 0
            while (fraction < SIGNIFICAND_BIT) {
                fraction = fraction shl 1
                shifts++
            }
            val exponent = -1022 - shifts
            val significand = fraction.toDouble() / SIGNIFICAND_BIT.toDouble()
            return exponent to significand
        }
        val exponent = rawExponent - 1023
        val significand = 1.0 + fractionBits.toDouble() / SIGNIFICAND_BIT.toDouble()
        return exponent to significand
    }

    private fun floorDiv(value: Int, divisor: Int): Int {
        val quotient = value / divisor
        return if (value % divisor != 0 && value < 0) {
            quotient - 1
        } else {
            quotient
        }
    }

    private fun ceilDiv(value: Int, divisor: Int): Int {
        val quotient = value / divisor
        return if (value % divisor != 0 && value > 0) {
            quotient + 1
        } else {
            quotient
        }
    }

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
        const val MIN_SCALE: Int = -20

        const val EXPONENT_SHIFT: Int = 52
        const val EXPONENT_MASK: Long = 0x7FF
        const val SIGNIFICAND_BIT: Long = 1L shl EXPONENT_SHIFT
        const val FRACTION_MASK: Long = SIGNIFICAND_BIT - 1
    }
}
