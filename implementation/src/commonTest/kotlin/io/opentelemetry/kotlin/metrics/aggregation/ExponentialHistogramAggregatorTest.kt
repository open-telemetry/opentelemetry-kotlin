package io.opentelemetry.kotlin.metrics.aggregation

import io.opentelemetry.kotlin.attributes.AttributesModel
import io.opentelemetry.kotlin.metrics.data.ExponentialHistogramPoint
import io.opentelemetry.kotlin.metrics.data.PointData
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

internal class ExponentialHistogramAggregatorTest {

    @Test
    fun `collect returns null before any measurement is recorded`() {
        assertNull(exponentialAggregator(maxScale = 0).collectPoint())
    }

    @Test
    fun `maps values to base2 buckets`() {
        val aggregator = exponentialAggregator(maxScale = 0)

        listOf(1.0, 2.0, 4.0, 8.0).forEach(aggregator::recordDouble)
        val point = aggregator.collectPoint() as ExponentialHistogramPoint

        assertEquals(4, point.count)
        assertEquals(-1, point.positiveBuckets.offset)
        assertEquals(listOf(1L, 1L, 1L, 1L), point.positiveBuckets.bucketCounts)
        assertTrue(point.negativeBuckets.bucketCounts.isEmpty())
    }

    @Test
    fun `maps values adjacent to powers of two`() {
        val power = 1024.0
        val justBelow = Double.fromBits(power.toRawBits() - 1)
        val justAbove = Double.fromBits(power.toRawBits() + 1)

        assertEquals(9, exponentialBucketIndex(power, maxScale = 0))
        assertEquals(9, exponentialBucketIndex(justBelow, maxScale = 0))
        assertEquals(10, exponentialBucketIndex(justAbove, maxScale = 0))

        val scaledIndex = 10 * (1 shl 20)
        assertEquals(scaledIndex - 1, exponentialBucketIndex(power, maxScale = 20))
        assertEquals(scaledIndex - 1, exponentialBucketIndex(justBelow, maxScale = 20))
        assertEquals(scaledIndex, exponentialBucketIndex(justAbove, maxScale = 20))
    }

    @Test
    fun `maps values adjacent to powers of two at negative scales`() {
        val power = 4.0
        val justBelow = Double.fromBits(power.toRawBits() - 1)
        val justAbove = Double.fromBits(power.toRawBits() + 1)

        assertEquals(0, exponentialBucketIndex(power, maxScale = -1))
        assertEquals(0, exponentialBucketIndex(justBelow, maxScale = -1))
        assertEquals(1, exponentialBucketIndex(justAbove, maxScale = -1))
    }

    @Test
    fun `records zero and negative measurements`() {
        val aggregator = exponentialAggregator(maxScale = 0)

        listOf(0.0, 0.0, -1.0, -2.0).forEach(aggregator::recordDouble)
        val point = aggregator.collectPoint() as ExponentialHistogramPoint

        assertEquals(4, point.count)
        assertEquals(2, point.zeroCount)
        assertEquals(0.0, point.zeroThreshold)
        assertEquals(listOf(1L, 1L), point.negativeBuckets.bucketCounts)
    }

    @Test
    fun `ignores NaN and infinities`() {
        val aggregator = exponentialAggregator(maxScale = 0)

        listOf(1.0, Double.NaN, 2.0, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY)
            .forEach(aggregator::recordDouble)
        val point = aggregator.collectPoint() as ExponentialHistogramPoint

        assertEquals(2, point.count)
        assertEquals(3.0, point.sum)
        assertEquals(1.0, point.min)
        assertEquals(2.0, point.max)
        assertEquals(2, point.positiveBuckets.bucketCounts.sum())
    }

    @Test
    fun `downscales to respect max size`() {
        val aggregator = exponentialAggregator(maxSize = 2, maxScale = 0)

        listOf(1.0, 2.0, 4.0, 8.0).forEach(aggregator::recordDouble)
        val point = aggregator.collectPoint() as ExponentialHistogramPoint

        assertTrue(point.positiveBuckets.bucketCounts.size <= 2)
        assertEquals(4, point.positiveBuckets.bucketCounts.sum())
        assertTrue(point.scale < 0)
    }

    @Test
    fun `downscales with mixed signs and exact buckets`() {
        val aggregator = exponentialAggregator(maxSize = 2, maxScale = 0)

        // Populate negatives first, then let a positive trigger downscaling to scale -1.
        listOf(-1.0, -2.0, 1.0, 4.0).forEach(aggregator::recordDouble)
        var point = aggregator.collectPoint() as ExponentialHistogramPoint
        assertEquals(-1, point.scale)

        // Record another positive, then let a negative recorded after downscaling trigger scale -2.
        listOf(2.0, -8.0).forEach(aggregator::recordDouble)
        point = aggregator.collectPoint() as ExponentialHistogramPoint

        assertEquals(-2, point.scale)
        assertEquals(6, point.count)
        assertEquals(-4.0, point.sum)
        assertEquals(-8.0, point.min)
        assertEquals(4.0, point.max)
        assertEquals(-1, point.positiveBuckets.offset)
        assertEquals(listOf(1L, 2L), point.positiveBuckets.bucketCounts)
        assertEquals(-1, point.negativeBuckets.offset)
        assertEquals(listOf(1L, 2L), point.negativeBuckets.bucketCounts)
    }

    @Test
    fun `respects max size across finite extremes`() {
        val aggregator = exponentialAggregator(maxSize = 2)

        aggregator.recordDouble(Double.MIN_VALUE)
        aggregator.recordDouble(Double.MAX_VALUE)
        val point = aggregator.collectPoint() as ExponentialHistogramPoint

        // MaxSize bounds the full exported range, including when downscaling reaches
        // the minimum supported scale. Subnormal values may be rounded to normal values:
        // https://opentelemetry.io/docs/specs/otel/metrics/sdk/#base2-exponential-bucket-histogram-aggregation
        assertEquals(2L, point.count)
        assertEquals(2L, point.positiveBuckets.bucketCounts.sum())
        assertTrue(
            point.positiveBuckets.bucketCounts.size <= 2,
            "Exported ${point.positiveBuckets.bucketCounts.size} buckets with maxSize=2",
        )
    }

    @Test
    fun `bounds the exported bucket range`() {
        val aggregator = exponentialAggregator(maxSize = 4, maxScale = 20)

        listOf(1.0, 1e9).forEach(aggregator::recordDouble)
        val point = aggregator.collectPoint() as ExponentialHistogramPoint

        assertTrue(point.positiveBuckets.bucketCounts.size <= 4)
        assertEquals(2, point.positiveBuckets.bucketCounts.sum())
    }

    @Test
    fun `reset clears accumulated measurements`() {
        val aggregator = exponentialAggregator(maxSize = 2, maxScale = 0)

        listOf(1.0, 2.0, 4.0, 8.0).forEach(aggregator::recordDouble)
        aggregator.reset()

        assertNull(aggregator.collectPoint())

        aggregator.recordDouble(1.0)
        val point = aggregator.collectPoint() as ExponentialHistogramPoint

        assertEquals(1, point.count)
        assertEquals(0, point.scale)
        assertEquals(listOf(1L), point.positiveBuckets.bucketCounts)
    }

    private fun exponentialAggregator(
        maxSize: Int = Aggregation.DEFAULT_MAX_SIZE,
        maxScale: Int = Aggregation.DEFAULT_MAX_SCALE,
    ): ExponentialHistogramAggregator =
        ExponentialHistogramAggregator(maxSize, maxScale, recordMinMax = true, recordSum = true)

    private fun exponentialBucketIndex(value: Double, maxScale: Int): Int {
        val aggregator = exponentialAggregator(maxScale = maxScale)
        aggregator.recordDouble(value)
        val point = aggregator.collectPoint() as ExponentialHistogramPoint
        return point.positiveBuckets.offset
    }

    private fun Aggregator.collectPoint(): PointData? =
        collect(AttributesModel(), startEpochNanos = 1, epochNanos = 2)
}
