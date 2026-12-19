package io.opentelemetry.kotlin.metrics.aggregation

import io.opentelemetry.kotlin.attributes.AttributesModel
import io.opentelemetry.kotlin.metrics.data.ExponentialHistogramPoint
import io.opentelemetry.kotlin.metrics.data.HistogramPoint
import io.opentelemetry.kotlin.metrics.data.PointData
import io.opentelemetry.kotlin.metrics.instrument.InstrumentValueType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull

internal class AggregatorFactoryTest {

    @Test
    fun `creates the aggregator for each aggregation`() {
        assertIs<DropAggregator>(Aggregation.Drop.newAggregator(InstrumentValueType.LONG, true))
        assertIs<LongSumAggregator>(
            Aggregation.Sum.newAggregator(InstrumentValueType.LONG, true),
        )
        assertIs<DoubleSumAggregator>(
            Aggregation.Sum.newAggregator(InstrumentValueType.DOUBLE, true),
        )
        assertIs<LongLastValueAggregator>(
            Aggregation.LastValue.newAggregator(InstrumentValueType.LONG, true),
        )
        assertIs<DoubleLastValueAggregator>(
            Aggregation.LastValue.newAggregator(InstrumentValueType.DOUBLE, true),
        )
        assertIs<ExplicitHistogramAggregator>(
            Aggregation.ExplicitBucketHistogram()
                .newAggregator(InstrumentValueType.DOUBLE, true),
        )
        assertIs<ExponentialHistogramAggregator>(
            Aggregation.Base2ExponentialBucketHistogram()
                .newAggregator(InstrumentValueType.DOUBLE, true),
        )
    }

    @Test
    fun `forwards explicit histogram configuration`() {
        val aggregation = Aggregation.ExplicitBucketHistogram(
            boundaries = listOf(10.0),
            recordMinMax = false,
        )
        val aggregator = aggregation.newAggregator(InstrumentValueType.DOUBLE, recordSum = false)

        aggregator.recordDouble(3.0)
        val point = aggregator.collectPoint() as HistogramPoint

        assertEquals(1, point.count)
        assertNull(point.sum)
        assertNull(point.min)
        assertNull(point.max)
    }

    @Test
    fun `forwards exponential histogram configuration`() {
        val aggregation = Aggregation.Base2ExponentialBucketHistogram(maxScale = -1)
        val aggregator = aggregation.newAggregator(InstrumentValueType.DOUBLE, recordSum = true)

        aggregator.recordDouble(4.0)
        val point = aggregator.collectPoint() as ExponentialHistogramPoint

        assertEquals(-1, point.scale)
        assertEquals(4.0, point.sum)
    }

    private fun Aggregator.collectPoint(): PointData? =
        collect(AttributesModel(), startEpochNanos = 1, epochNanos = 2)
}
