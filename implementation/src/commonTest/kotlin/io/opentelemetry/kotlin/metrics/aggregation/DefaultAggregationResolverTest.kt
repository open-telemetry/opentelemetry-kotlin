package io.opentelemetry.kotlin.metrics.aggregation

import io.opentelemetry.kotlin.metrics.instrument.Advice
import io.opentelemetry.kotlin.metrics.instrument.InstrumentDescriptor
import io.opentelemetry.kotlin.metrics.instrument.InstrumentKind
import io.opentelemetry.kotlin.metrics.instrument.InstrumentValueType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

internal class DefaultAggregationResolverTest {

    @Test
    fun `defaults for counter-like instruments are sum`() {
        val resolver = DefaultAggregationResolver
        val counter = instrument(kind = InstrumentKind.COUNTER)
        val observableCounter = instrument(kind = InstrumentKind.OBSERVABLE_COUNTER)
        val upDownCounter = instrument(kind = InstrumentKind.UP_DOWN_COUNTER)
        val observableUpDownCounter = instrument(kind = InstrumentKind.OBSERVABLE_UP_DOWN_COUNTER)

        assertEquals(Aggregation.Sum, resolver.resolve(counter))
        assertEquals(Aggregation.Sum, resolver.resolve(observableCounter))
        assertEquals(Aggregation.Sum, resolver.resolve(upDownCounter))
        assertEquals(Aggregation.Sum, resolver.resolve(observableUpDownCounter))
    }

    @Test
    fun `defaults for gauge-like instruments are last value`() {
        val resolver = DefaultAggregationResolver
        val gauge = instrument(kind = InstrumentKind.GAUGE)
        val observableGauge = instrument(kind = InstrumentKind.OBSERVABLE_GAUGE)

        assertEquals(Aggregation.LastValue, resolver.resolve(gauge))
        assertEquals(Aggregation.LastValue, resolver.resolve(observableGauge))
    }

    @Test
    fun `default for histogram is explicit bucket histogram`() {
        val resolver = DefaultAggregationResolver
        val histogram = instrument(kind = InstrumentKind.HISTOGRAM)

        val aggregation = resolver.resolve(histogram) as Aggregation.ExplicitBucketHistogram

        assertEquals(Aggregation.DEFAULT_EXPLICIT_BUCKET_BOUNDARIES, aggregation.boundaries)
        assertTrue(aggregation.recordMinMax)
    }

    @Test
    fun `histogram advice is honored when boundaries are valid`() {
        val resolver = DefaultAggregationResolver
        val histogram = instrument(
            kind = InstrumentKind.HISTOGRAM,
            advice = Advice.Histogram(
                attributeKeys = null,
                explicitBucketBoundaries = listOf(1.0, 2.0),
            ),
        )
        val aggregation = resolver.resolve(histogram) as Aggregation.ExplicitBucketHistogram

        assertEquals(listOf(1.0, 2.0), aggregation.boundaries)
    }

    @Test
    fun `histogram advice falls back to defaults when boundaries are invalid`() {
        val resolver = DefaultAggregationResolver
        val histogram = instrument(
            kind = InstrumentKind.HISTOGRAM,
            advice = Advice.Histogram(
                attributeKeys = null,
                explicitBucketBoundaries = listOf(2.0, 1.0),
            ),
        )
        val aggregation = resolver.resolve(histogram) as Aggregation.ExplicitBucketHistogram

        assertEquals(Aggregation.DEFAULT_EXPLICIT_BUCKET_BOUNDARIES, aggregation.boundaries)
    }

    private fun instrument(
        kind: InstrumentKind,
        advice: Advice = Advice.Empty,
    ): InstrumentDescriptor = InstrumentDescriptor(
        name = "test",
        unit = null,
        description = null,
        kind = kind,
        valueType = InstrumentValueType.DOUBLE,
        advice = advice,
    )
}
