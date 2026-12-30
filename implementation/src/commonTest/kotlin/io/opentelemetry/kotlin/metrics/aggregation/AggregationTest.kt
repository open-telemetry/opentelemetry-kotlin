package io.opentelemetry.kotlin.metrics.aggregation

import io.opentelemetry.kotlin.metrics.instrument.InstrumentKind
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

internal class AggregationTest {

    @Test
    fun `aggregation compatibility depends on instrument kind`() {
        val gauges = setOf(InstrumentKind.GAUGE, InstrumentKind.OBSERVABLE_GAUGE)
        val histogramKinds = setOf(InstrumentKind.COUNTER, InstrumentKind.HISTOGRAM)
        for (kind in InstrumentKind.entries) {
            assertTrue(Aggregation.Default.isCompatibleWith(kind))
            assertTrue(Aggregation.Drop.isCompatibleWith(kind))
            assertEquals(kind !in gauges, Aggregation.Sum.isCompatibleWith(kind))
            assertEquals(kind in gauges, Aggregation.LastValue.isCompatibleWith(kind))
            assertEquals(kind in histogramKinds, Aggregation.ExplicitBucketHistogram().isCompatibleWith(kind))
            assertEquals(kind in histogramKinds, Aggregation.Base2ExponentialBucketHistogram().isCompatibleWith(kind))
        }
    }

    @Test
    fun `drop ignores measurements and has no configuration`() {
        assertEquals("drop", Aggregation.Drop.name)
        assertEquals(Aggregation.Drop, Aggregation.Drop)
    }

    @Test
    fun `sum has no configuration`() {
        assertEquals("sum", Aggregation.Sum.name)
        assertEquals(Aggregation.Sum, Aggregation.Sum)
    }

    @Test
    fun `last value has no configuration`() {
        assertEquals("last_value", Aggregation.LastValue.name)
        assertEquals(Aggregation.LastValue, Aggregation.LastValue)
    }

    @Test
    fun `explicit bucket histogram uses the spec default boundaries`() {
        val aggregation = Aggregation.ExplicitBucketHistogram()

        assertEquals(
            listOf(
                0.0,
                5.0,
                10.0,
                25.0,
                50.0,
                75.0,
                100.0,
                250.0,
                500.0,
                750.0,
                1000.0,
                2500.0,
                5000.0,
                7500.0,
                10000.0,
            ),
            aggregation.boundaries,
        )
        assertTrue(aggregation.recordMinMax)
        assertEquals("explicit_bucket_histogram", aggregation.name)
    }

    @Test
    fun `explicit bucket histogram snapshots caller supplied boundaries`() {
        val boundaries = mutableListOf(1.0, 2.0)
        val aggregation = Aggregation.ExplicitBucketHistogram(boundaries)
        val hashCode = aggregation.hashCode()

        boundaries[0] = Double.NaN
        boundaries.add(3.0)

        assertEquals(listOf(1.0, 2.0), aggregation.boundaries)
        assertEquals(hashCode, aggregation.hashCode())
        assertEquals(
            Aggregation.ExplicitBucketHistogram(listOf(1.0, 2.0)),
            aggregation,
        )
    }

    @Test
    fun `explicit bucket histogram accepts custom boundaries`() {
        val aggregation = Aggregation.ExplicitBucketHistogram(
            boundaries = listOf(-5.0, 0.0, 10.5),
            recordMinMax = false,
        )

        assertEquals(listOf(-5.0, 0.0, 10.5), aggregation.boundaries)
        assertFalse(aggregation.recordMinMax)
    }

    @Test
    fun `explicit bucket histogram accepts an empty boundary list`() {
        assertEquals(emptyList(), Aggregation.ExplicitBucketHistogram(boundaries = emptyList()).boundaries)
    }

    @Test
    fun `explicit bucket histogram rejects non-finite boundaries`() {
        listOf(
            Double.NaN,
            Double.POSITIVE_INFINITY,
            Double.NEGATIVE_INFINITY,
        ).forEach { invalid ->
            assertFailsWith<IllegalArgumentException>(invalid.toString()) {
                Aggregation.ExplicitBucketHistogram(boundaries = listOf(0.0, invalid))
            }
        }
    }

    @Test
    fun `explicit bucket histogram rejects boundaries that are not strictly increasing`() {
        listOf(
            listOf(5.0, 0.0),
            listOf(0.0, 0.0),
            listOf(1.0, 2.0, 1.5),
        ).forEach { invalid ->
            assertFailsWith<IllegalArgumentException>(invalid.toString()) {
                Aggregation.ExplicitBucketHistogram(boundaries = invalid)
            }
        }
    }

    @Test
    fun `base2 exponential histogram uses the spec defaults`() {
        val aggregation = Aggregation.Base2ExponentialBucketHistogram()

        assertEquals(160, aggregation.maxSize)
        assertEquals(20, aggregation.maxScale)
        assertTrue(aggregation.recordMinMax)
        assertEquals("base2_exponential_bucket_histogram", aggregation.name)
    }

    @Test
    fun `base2 exponential histogram accepts the supported scale range`() {
        listOf(-10, 0, 20).forEach { scale ->
            val aggregation = Aggregation.Base2ExponentialBucketHistogram(maxScale = scale)

            assertEquals(scale, aggregation.maxScale)
        }
    }

    @Test
    fun `base2 exponential histogram rejects an unsupported scale`() {
        listOf(-11, 21).forEach { scale ->
            assertFailsWith<IllegalArgumentException>(scale.toString()) {
                Aggregation.Base2ExponentialBucketHistogram(maxScale = scale)
            }
        }
    }

    @Test
    fun `base2 exponential histogram requires at least two buckets`() {
        assertFailsWith<IllegalArgumentException> {
            Aggregation.Base2ExponentialBucketHistogram(maxSize = 1)
        }
        assertEquals(2, Aggregation.Base2ExponentialBucketHistogram(maxSize = 2).maxSize)
    }

    @Test
    fun `aggregations with different configuration are not equal`() {
        assertFalse(Aggregation.Sum.equals(Aggregation.LastValue))
        assertTrue(
            Aggregation.ExplicitBucketHistogram() !=
                Aggregation.ExplicitBucketHistogram(boundaries = listOf(1.0))
        )
        assertTrue(
            Aggregation.Base2ExponentialBucketHistogram() !=
                Aggregation.Base2ExponentialBucketHistogram(maxSize = 10)
        )
    }
}
