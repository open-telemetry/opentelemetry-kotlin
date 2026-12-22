package io.opentelemetry.kotlin.metrics.aggregation

import io.opentelemetry.kotlin.attributes.AttributesModel
import io.opentelemetry.kotlin.metrics.data.DoublePoint
import io.opentelemetry.kotlin.metrics.data.LongPoint
import io.opentelemetry.kotlin.metrics.data.PointData
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

internal class AggregatorTest {

    @Test
    fun `collect returns null before any measurement is recorded`() {
        listOf(
            DropAggregator,
            LongSumAggregator(),
            DoubleSumAggregator(),
            LongLastValueAggregator(),
            DoubleLastValueAggregator(),
        ).forEach { aggregator ->
            assertNull(aggregator.collectPoint())
        }
    }

    @Test
    fun `drop discards every measurement`() {
        listOf(1.0, 2.0, Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY)
            .forEach(DropAggregator::recordDouble)

        assertNull(DropAggregator.collectPoint())
    }

    @Test
    fun `sum adds finite long measurements`() {
        val aggregator = LongSumAggregator()

        aggregator.recordLong(1)
        aggregator.recordLong(2)
        aggregator.recordLong(3)

        assertEquals(6, (aggregator.collectPoint() as LongPoint).value)
    }

    @Test
    fun `long sum converts finite double measurements to long`() {
        val aggregator = LongSumAggregator()

        listOf(1.5, 2.5, Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY)
            .forEach(aggregator::recordDouble)

        assertEquals(3L, (aggregator.collectPoint() as LongPoint).value)
    }

    @Test
    fun `sum ignores NaN and infinities`() {
        val aggregator = DoubleSumAggregator()

        listOf(5.0, Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY, 3.0)
            .forEach(aggregator::recordDouble)

        assertEquals(8.0, (aggregator.collectPoint() as DoublePoint).value)
    }

    @Test
    fun `double sum records long measurements`() {
        val aggregator = DoubleSumAggregator()

        aggregator.recordLong(4)
        aggregator.recordLong(5)

        assertEquals(9.0, (aggregator.collectPoint() as DoublePoint).value)
    }

    @Test
    fun `last value keeps the latest finite measurement`() {
        val aggregator = DoubleLastValueAggregator()

        aggregator.recordDouble(3.0)
        aggregator.recordDouble(1.0)
        aggregator.recordDouble(2.0)
        listOf(Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY).forEach { value ->
            aggregator.recordDouble(value)
            assertEquals(2.0, (aggregator.collectPoint() as DoublePoint).value)
        }
    }

    @Test
    fun `double last value records long measurements`() {
        val aggregator = DoubleLastValueAggregator()

        aggregator.recordLong(4)

        assertEquals(4.0, (aggregator.collectPoint() as DoublePoint).value)
    }

    @Test
    fun `long last value keeps the latest long measurement`() {
        val aggregator = LongLastValueAggregator()

        aggregator.recordLong(1)
        aggregator.recordLong(7)

        assertEquals(7L, (aggregator.collectPoint() as LongPoint).value)
    }

    @Test
    fun `long last value converts finite double measurements to long`() {
        val aggregator = LongLastValueAggregator()

        listOf(2.5, Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY)
            .forEach(aggregator::recordDouble)

        assertEquals(2L, (aggregator.collectPoint() as LongPoint).value)
    }

    @Test
    fun `reset clears accumulated measurements`() {
        val sum = LongSumAggregator()
        sum.recordLong(5)
        sum.reset()

        val lastValue = DoubleLastValueAggregator()
        lastValue.recordDouble(1.0)
        lastValue.reset()

        assertNull(sum.collectPoint())
        assertNull(lastValue.collectPoint())
    }

    private fun Aggregator.collectPoint(): PointData? =
        collect(AttributesModel(), startEpochNanos = 1, epochNanos = 2)
}
