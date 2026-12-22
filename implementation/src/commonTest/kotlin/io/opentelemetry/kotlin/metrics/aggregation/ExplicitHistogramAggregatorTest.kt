package io.opentelemetry.kotlin.metrics.aggregation

import io.opentelemetry.kotlin.attributes.AttributesModel
import io.opentelemetry.kotlin.metrics.data.HistogramPoint
import io.opentelemetry.kotlin.metrics.data.PointData
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

internal class ExplicitHistogramAggregatorTest {

    @Test
    fun `collect returns null before any measurement is recorded`() {
        val aggregator = ExplicitHistogramAggregator(
            boundaries = listOf(0.0, 5.0),
            recordMinMax = true,
            recordSum = true,
        )

        assertNull(aggregator.collectPoint())
    }

    @Test
    fun `buckets finite measurements`() {
        val aggregator = ExplicitHistogramAggregator(
            boundaries = listOf(0.0, 5.0, 10.0),
            recordMinMax = true,
            recordSum = true,
        )

        listOf(
            -1.0,
            0.0,
            1.0,
            5.0,
            6.0,
            10.0,
            11.0,
            Double.NaN,
            Double.POSITIVE_INFINITY,
            Double.NEGATIVE_INFINITY,
        ).forEach(aggregator::recordDouble)
        val point = aggregator.collectPoint() as HistogramPoint

        assertEquals(7, point.count)
        assertEquals(listOf(2L, 2L, 2L, 1L), point.counts)
        assertEquals(32.0, point.sum)
        assertEquals(-1.0, point.min)
        assertEquals(11.0, point.max)
    }

    @Test
    fun `records long measurements`() {
        val aggregator = ExplicitHistogramAggregator(
            boundaries = listOf(5.0, 10.0),
            recordMinMax = true,
            recordSum = true,
        )

        listOf(1L, 7L, 12L).forEach(aggregator::recordLong)
        val point = aggregator.collectPoint() as HistogramPoint

        assertEquals(3, point.count)
        assertEquals(listOf(1L, 1L, 1L), point.counts)
        assertEquals(20.0, point.sum)
        assertEquals(1.0, point.min)
        assertEquals(12.0, point.max)
    }

    @Test
    fun `can omit min max and sum`() {
        val aggregator = ExplicitHistogramAggregator(
            boundaries = listOf(10.0),
            recordMinMax = false,
            recordSum = false,
        )

        aggregator.recordDouble(3.0)
        val point = aggregator.collectPoint() as HistogramPoint

        assertEquals(1, point.count)
        assertEquals(listOf(1L, 0L), point.counts)
        assertNull(point.sum)
        assertNull(point.min)
        assertNull(point.max)
    }

    @Test
    fun `ignores non finite measurements`() {
        val aggregator = ExplicitHistogramAggregator(
            boundaries = listOf(0.0, 5.0),
            recordMinMax = true,
            recordSum = true,
        )

        listOf(Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY)
            .forEach(aggregator::recordDouble)

        assertNull(aggregator.collectPoint())
    }

    @Test
    fun `reset clears accumulated measurements`() {
        val aggregator = ExplicitHistogramAggregator(
            boundaries = listOf(5.0, 10.0),
            recordMinMax = true,
            recordSum = true,
        )

        aggregator.recordDouble(3.0)
        aggregator.reset()

        assertNull(aggregator.collectPoint())

        aggregator.recordDouble(12.0)
        val point = aggregator.collectPoint() as HistogramPoint

        assertEquals(1, point.count)
        assertEquals(listOf(0L, 0L, 1L), point.counts)
        assertEquals(12.0, point.sum)
        assertEquals(12.0, point.min)
        assertEquals(12.0, point.max)
    }

    private fun Aggregator.collectPoint(): PointData? =
        collect(AttributesModel(), startEpochNanos = 1, epochNanos = 2)
}
