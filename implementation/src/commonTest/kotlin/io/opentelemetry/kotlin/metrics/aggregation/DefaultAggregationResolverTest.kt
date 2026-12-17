package io.opentelemetry.kotlin.metrics.aggregation

import io.opentelemetry.kotlin.error.FakeSdkErrorHandler
import io.opentelemetry.kotlin.error.SdkError
import io.opentelemetry.kotlin.error.setProcessSdkErrorHandler
import io.opentelemetry.kotlin.metrics.instrument.Advice
import io.opentelemetry.kotlin.metrics.instrument.InstrumentDescriptor
import io.opentelemetry.kotlin.metrics.instrument.InstrumentKind
import io.opentelemetry.kotlin.metrics.instrument.InstrumentValueType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

internal class DefaultAggregationResolverTest {

    @Test
    fun `counter and up down counter default to sum`() {
        listOf(
            InstrumentKind.COUNTER,
            InstrumentKind.OBSERVABLE_COUNTER,
            InstrumentKind.UP_DOWN_COUNTER,
            InstrumentKind.OBSERVABLE_UP_DOWN_COUNTER,
        ).forEach { kind ->
            assertEquals(Aggregation.Sum, DefaultAggregationResolver.resolve(instrument(kind)))
        }
    }

    @Test
    fun `gauge defaults to last value`() {
        listOf(InstrumentKind.GAUGE, InstrumentKind.OBSERVABLE_GAUGE).forEach { kind ->
            assertEquals(Aggregation.LastValue, DefaultAggregationResolver.resolve(instrument(kind)))
        }
    }

    @Test
    fun `histogram defaults to explicit buckets and honors advice`() {
        val default = DefaultAggregationResolver.resolve(instrument(InstrumentKind.HISTOGRAM))
        assertEquals(
            Aggregation.DEFAULT_EXPLICIT_BUCKET_BOUNDARIES,
            assertIs<Aggregation.ExplicitBucketHistogram>(default).boundaries,
        )

        val advised = DefaultAggregationResolver.resolve(
            instrument(
                kind = InstrumentKind.HISTOGRAM,
                advice = Advice.Histogram(
                    attributeKeys = null,
                    explicitBucketBoundaries = listOf(1.0, 2.0),
                ),
            ),
        )
        assertEquals(
            listOf(1.0, 2.0),
            assertIs<Aggregation.ExplicitBucketHistogram>(advised).boundaries,
        )
    }

    @Test
    fun `invalid histogram advice uses defaults and reports misuse`() {
        val handler = FakeSdkErrorHandler()
        setProcessSdkErrorHandler(null)
        check(setProcessSdkErrorHandler(handler))
        try {
            val resolved = DefaultAggregationResolver.resolve(
                instrument(InstrumentKind.HISTOGRAM, Advice.Histogram(null, listOf(2.0, 1.0))),
            )
            val boundaries = assertIs<Aggregation.ExplicitBucketHistogram>(resolved).boundaries
            assertEquals(Aggregation.DEFAULT_EXPLICIT_BUCKET_BOUNDARIES, boundaries)
            assertIs<SdkError.ApiMisuse>(handler.errors.single())
        } finally {
            setProcessSdkErrorHandler(null)
        }
    }

    private fun instrument(
        kind: InstrumentKind,
        advice: Advice = Advice.Empty,
    ): InstrumentDescriptor = InstrumentDescriptor(
        name = "instrument",
        unit = null,
        description = null,
        kind = kind,
        valueType = InstrumentValueType.DOUBLE,
        advice = advice,
    )
}
