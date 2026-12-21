package io.opentelemetry.kotlin.metrics.aggregation

import io.opentelemetry.kotlin.attributes.AttributesModel
import io.opentelemetry.kotlin.metrics.data.DoublePoint
import io.opentelemetry.kotlin.metrics.data.ExponentialHistogramPoint
import io.opentelemetry.kotlin.metrics.data.HistogramPoint
import io.opentelemetry.kotlin.metrics.data.LongPoint
import io.opentelemetry.kotlin.metrics.data.PointData
import io.opentelemetry.kotlin.metrics.instrument.InstrumentValueType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

internal class AggregatorTest {

    @Test
    fun `drop discards every measurement`() {
        val aggregator = Aggregation.Drop.createAggregator(InstrumentValueType.DOUBLE)

        listOf(1.0, 2.0, Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY)
            .forEach(aggregator::recordDouble)

        assertNull(aggregator.collectPoint())
    }

    @Test
    fun `sum adds finite long measurements`() {
        val aggregator = Aggregation.Sum.createAggregator(InstrumentValueType.LONG)

        aggregator.recordLong(1)
        aggregator.recordLong(2)
        aggregator.recordLong(3)

        assertEquals(6, (aggregator.collectPoint() as LongPoint).value)
    }

    @Test
    fun `sum ignores NaN and infinities`() {
        val aggregator = Aggregation.Sum.createAggregator(InstrumentValueType.DOUBLE)

        listOf(5.0, Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY, 3.0)
            .forEach(aggregator::recordDouble)

        assertEquals(8.0, (aggregator.collectPoint() as DoublePoint).value)
    }

    @Test
    fun `last value keeps the latest finite measurement`() {
        val aggregator = Aggregation.LastValue.createAggregator(InstrumentValueType.DOUBLE)

        aggregator.recordDouble(3.0)
        aggregator.recordDouble(1.0)
        aggregator.recordDouble(2.0)
        listOf(Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY).forEach { value ->
            aggregator.recordDouble(value)
            assertEquals(2.0, (aggregator.collectPoint() as DoublePoint).value)
        }
    }

    @Test
    fun `explicit histogram buckets finite measurements`() {
        val aggregation = Aggregation.ExplicitBucketHistogram(
            boundaries = listOf(0.0, 5.0, 10.0),
        )
        val aggregator = aggregation.createAggregator(InstrumentValueType.DOUBLE)

        listOf(-1.0, 0.0, 1.0, 5.0, 6.0, 10.0, 11.0, Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY)
            .forEach(aggregator::recordDouble)
        val point = aggregator.collectPoint() as HistogramPoint

        assertEquals(7, point.count)
        assertEquals(listOf(2L, 2L, 2L, 1L), point.counts)
        assertEquals(32.0, point.sum)
        assertEquals(-1.0, point.min)
        assertEquals(11.0, point.max)
    }

    @Test
    fun `explicit histogram can omit min max and sum`() {
        val aggregation = Aggregation.ExplicitBucketHistogram(
            boundaries = listOf(10.0),
            recordMinMax = false,
        )
        val aggregator = aggregation.createAggregator(InstrumentValueType.DOUBLE, recordSum = false)

        aggregator.recordDouble(3.0)
        val point = aggregator.collectPoint() as HistogramPoint

        assertEquals(1, point.count)
        assertNull(point.sum)
        assertNull(point.min)
        assertNull(point.max)
    }

    @Test
    fun `exponential histogram maps values to base2 buckets`() {
        val aggregation = Aggregation.Base2ExponentialBucketHistogram(maxScale = 0)
        val aggregator = aggregation.createAggregator(InstrumentValueType.DOUBLE)

        listOf(1.0, 2.0, 4.0, 8.0).forEach(aggregator::recordDouble)
        val point = aggregator.collectPoint() as ExponentialHistogramPoint

        assertEquals(4, point.count)
        assertEquals(-1, point.positiveBuckets.offset)
        assertEquals(listOf(1L, 1L, 1L, 1L), point.positiveBuckets.bucketCounts)
        assertTrue(point.negativeBuckets.bucketCounts.isEmpty())
    }

    @Test
    fun `exponential histogram maps values adjacent to powers of two`() {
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
    fun `exponential histogram maps values adjacent to powers of two at negative scales`() {
        val power = 4.0
        val justBelow = Double.fromBits(power.toRawBits() - 1)
        val justAbove = Double.fromBits(power.toRawBits() + 1)

        assertEquals(0, exponentialBucketIndex(power, maxScale = -1))
        assertEquals(0, exponentialBucketIndex(justBelow, maxScale = -1))
        assertEquals(1, exponentialBucketIndex(justAbove, maxScale = -1))
    }

    @Test
    fun `exponential histogram records zero and negative measurements`() {
        val aggregation = Aggregation.Base2ExponentialBucketHistogram(maxScale = 0)
        val aggregator = aggregation.createAggregator(InstrumentValueType.DOUBLE)

        listOf(0.0, 0.0, -1.0, -2.0).forEach(aggregator::recordDouble)
        val point = aggregator.collectPoint() as ExponentialHistogramPoint

        assertEquals(4, point.count)
        assertEquals(2, point.zeroCount)
        assertEquals(0.0, point.zeroThreshold)
        assertEquals(listOf(1L, 1L), point.negativeBuckets.bucketCounts)
    }

    @Test
    fun `exponential histogram ignores NaN and infinities`() {
        val aggregation = Aggregation.Base2ExponentialBucketHistogram(maxScale = 0)
        val aggregator = aggregation.createAggregator(InstrumentValueType.DOUBLE)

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
    fun `exponential histogram downscales to respect max size`() {
        val aggregation = Aggregation.Base2ExponentialBucketHistogram(
            maxSize = 2,
            maxScale = 0,
        )
        val aggregator = aggregation.createAggregator(InstrumentValueType.DOUBLE)

        listOf(1.0, 2.0, 4.0, 8.0).forEach(aggregator::recordDouble)
        val point = aggregator.collectPoint() as ExponentialHistogramPoint

        assertTrue(point.positiveBuckets.bucketCounts.size <= 2)
        assertEquals(4, point.positiveBuckets.bucketCounts.sum())
        assertTrue(point.scale < 0)
    }

    @Test
    fun `exponential histogram respects max size across finite extremes`() {
        val aggregation = Aggregation.Base2ExponentialBucketHistogram(maxSize = 2)
        val aggregator = aggregation.createAggregator(InstrumentValueType.DOUBLE)

        aggregator.recordDouble(Double.MIN_VALUE)
        aggregator.recordDouble(Double.MAX_VALUE)
        val point = aggregator.collectPoint() as ExponentialHistogramPoint

        // MaxSize bounds the full exported range, including when downscaling reaches
        // the minimum supported scale. Subnormal values may be rounded to normal values:
        // https://opentelemetry.io/docs/specs/otel/metrics/sdk/#base2-exponential-bucket-histogram-aggregation
        assertEquals(2L, point.count)
        assertEquals(2L, point.positiveBuckets.bucketCounts.sum())
        assertTrue(
            point.positiveBuckets.bucketCounts.size <= aggregation.maxSize,
            "Exported ${point.positiveBuckets.bucketCounts.size} buckets with " +
                "maxSize=${aggregation.maxSize}",
        )
    }

    @Test
    fun `exponential histogram bounds the exported bucket range`() {
        val aggregation = Aggregation.Base2ExponentialBucketHistogram(
            maxSize = 4,
            maxScale = 20,
        )
        val aggregator = aggregation.createAggregator(InstrumentValueType.DOUBLE)

        listOf(1.0, 1e9).forEach(aggregator::recordDouble)
        val point = aggregator.collectPoint() as ExponentialHistogramPoint

        assertTrue(point.positiveBuckets.bucketCounts.size <= 4)
        assertEquals(2, point.positiveBuckets.bucketCounts.sum())
    }

    private fun exponentialBucketIndex(value: Double, maxScale: Int): Int {
        val aggregation = Aggregation.Base2ExponentialBucketHistogram(maxScale = maxScale)
        val aggregator = aggregation.createAggregator(InstrumentValueType.DOUBLE)
        aggregator.recordDouble(value)
        val point = aggregator.collectPoint() as ExponentialHistogramPoint
        return point.positiveBuckets.offset
    }

    private fun Aggregation.createAggregator(
        valueType: InstrumentValueType,
        recordSum: Boolean = true,
    ): Aggregator = newAggregator(valueType, recordSum)

    private fun Aggregator.collectPoint(): PointData? =
        collect(AttributesModel(), startEpochNanos = 1, epochNanos = 2)
}
