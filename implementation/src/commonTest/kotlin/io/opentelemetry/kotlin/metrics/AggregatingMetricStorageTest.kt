package io.opentelemetry.kotlin.metrics

import io.opentelemetry.kotlin.Clock
import io.opentelemetry.kotlin.FakeInstrumentationScopeInfo
import io.opentelemetry.kotlin.attributes.AttributeValue
import io.opentelemetry.kotlin.attributes.AttributesModel
import io.opentelemetry.kotlin.clock.FakeClock
import io.opentelemetry.kotlin.context.FakeContext
import io.opentelemetry.kotlin.metrics.aggregation.Aggregation
import io.opentelemetry.kotlin.metrics.data.AggregationTemporality
import io.opentelemetry.kotlin.metrics.data.ExponentialHistogramData
import io.opentelemetry.kotlin.metrics.data.GaugeData
import io.opentelemetry.kotlin.metrics.data.HistogramData
import io.opentelemetry.kotlin.metrics.data.SumData
import io.opentelemetry.kotlin.metrics.instrument.InstrumentDescriptor
import io.opentelemetry.kotlin.metrics.instrument.InstrumentKind
import io.opentelemetry.kotlin.metrics.instrument.InstrumentValueType
import io.opentelemetry.kotlin.metrics.view.AttributesProcessor
import io.opentelemetry.kotlin.metrics.view.InstrumentSelector
import io.opentelemetry.kotlin.metrics.view.View
import io.opentelemetry.kotlin.resource.FakeResource
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

internal class AggregatingMetricStorageTest {

    @Test
    fun `sums measurements separately for each attribute set`() {
        val storage = storage()

        storage.recordLong(2, attributes("http.method" to "GET"), FakeContext())
        storage.recordLong(3, attributes("http.method" to "GET"), FakeContext())
        storage.recordLong(4, attributes("http.method" to "POST"), FakeContext())

        val points = storage.collectPoints()
        assertEquals(2, points.size)
        assertEquals(5L, points.first { it.attributes["http.method"] == "GET" }.value)
        assertEquals(4L, points.first { it.attributes["http.method"] == "POST" }.value)
    }

    @Test
    fun `attribute processor merges series before aggregation`() {
        val view = View(
            selector = InstrumentSelector(),
            attributesProcessor = AttributesProcessor.AllowList(setOf("service")),
        )
        val storage = storage(view = view)

        storage.recordLong(2, attributes("service" to "api", "region" to "eu"), FakeContext())
        storage.recordLong(3, attributes("service" to "api", "region" to "us"), FakeContext())

        val points = storage.collectPoints()
        assertEquals(1, points.size)
        assertEquals(5L, points.single().value)
        assertEquals(mapOf("service" to "api"), points.single().attributes)
    }

    @Test
    fun `delta collection resets the interval`() {
        val storage = storage(temporality = AggregationTemporality.DELTA)

        storage.recordLong(1, AttributesModel(), FakeContext())
        assertEquals(1L, storage.collectPoints(timestamp = 10).single().value)
        storage.recordLong(2, AttributesModel(), FakeContext())
        val second = storage.collectPoints(timestamp = 20).single()

        assertEquals(2L, second.value)
        assertEquals(10L, second.startEpochNanos)
        assertEquals(20L, second.epochNanos)
    }

    @Test
    fun `first delta collection has a specified start timestamp`() {
        val storage = storage(temporality = AggregationTemporality.DELTA)

        storage.recordLong(1, AttributesModel(), FakeContext())
        val point = storage.collectPoints().single()

        // This requirement is in the Development section of the SDK specification.
        // PointData permits zero for unspecified timestamps, but the first delta interval
        // must start at instrument creation:
        // https://opentelemetry.io/docs/specs/otel/metrics/sdk/#start-timestamps
        assertTrue(point.startEpochNanos > 0, "The first delta interval must have a start timestamp")
    }

    @Test
    fun `cumulative collection retains previous measurements`() {
        val storage = storage(temporality = AggregationTemporality.CUMULATIVE)

        storage.recordLong(1, AttributesModel(), FakeContext())
        assertEquals(1L, storage.collectPoints(timestamp = 10).single().value)
        storage.recordLong(2, AttributesModel(), FakeContext())
        val second = storage.collectPoints(timestamp = 20).single()

        assertEquals(3L, second.value)
        assertEquals(1L, second.startEpochNanos)
        assertEquals(20L, second.epochNanos)
    }

    @Test
    fun `last value cumulative collection retains last recorded value`() {
        val storage = storage(
            aggregation = Aggregation.LastValue,
            temporality = AggregationTemporality.CUMULATIVE,
        )

        storage.recordLong(1, AttributesModel(), FakeContext())
        assertEquals(1L, storage.collectGaugePoints(timestamp = 10).single().value)
        assertEquals(1L, storage.collectGaugePoints(timestamp = 20).single().value)

        storage.recordLong(2, AttributesModel(), FakeContext())
        assertEquals(2L, storage.collectGaugePoints(timestamp = 30).single().value)
    }

    @Test
    fun `cardinality limit one exports only overflow`() {
        val view = View(selector = InstrumentSelector(), cardinalityLimit = 1)
        val storage = storage(view = view)

        storage.recordLong(1, attributes("id" to "a"), FakeContext())
        storage.recordLong(2, attributes("id" to "b"), FakeContext())

        val points = storage.collectPoints()
        assertEquals(1, points.size)
        assertEquals(mapOf("otel.metric.overflow" to true), points.single().attributes)
        assertEquals(3L, points.single().value)
    }

    @Test
    fun `caller supplied overflow marker cannot create an overflow point`() {
        val storage = storage(view = View(selector = InstrumentSelector(), cardinalityLimit = 2))

        storage.recordLong(1, attributes("otel.metric.overflow" to true), FakeContext())

        val points = storage.collectPoints()
        assertEquals(1, points.size)
        assertFalse(points.single().attributes.containsKey("otel.metric.overflow"))
        assertEquals(1L, points.single().value)
    }

    @Test
    fun `delta cardinality limit one exports only overflow`() {
        assertOverflowWithinLimit(1, AggregationTemporality.DELTA)
    }

    @Test
    fun `cumulative cardinality limits include the overflow series`() {
        for (limit in listOf(2, 4)) {
            assertOverflowWithinLimit(limit, AggregationTemporality.CUMULATIVE)
        }
    }

    @Test
    fun `delta cardinality limits include the overflow series`() {
        for (limit in listOf(2, 4)) {
            assertOverflowWithinLimit(limit, AggregationTemporality.DELTA)
        }
    }

    private fun assertOverflowWithinLimit(limit: Int, temporality: AggregationTemporality) {
        val storage = storage(
            temporality = temporality,
            view = View(selector = InstrumentSelector(), cardinalityLimit = limit),
        )
        val distinctAttributeSets = limit + 2
        for (id in 0 until distinctAttributeSets) {
            storage.recordLong(1, attributes("id" to id.toString()), FakeContext())
        }
        // Revisit every series after overflow starts, so both ordinary and overflow
        // measurements must still be included exactly once.
        for (id in 0 until distinctAttributeSets) {
            storage.recordLong(2, attributes("id" to id.toString()), FakeContext())
        }

        val points = storage.collectPoints()
        assertEquals(
            distinctAttributeSets * 3L,
            points.sumOf { it.value },
            "Lost measurements with limit=$limit",
        )
        assertEquals(limit, points.size, "Overflow must count toward limit=$limit")
        val overflow = points.single { it.attributes["otel.metric.overflow"] == true }
        assertEquals(mapOf("otel.metric.overflow" to true), overflow.attributes)
        val ordinary = points.filterNot { it.attributes["otel.metric.overflow"] == true }
        assertEquals(limit - 1, ordinary.size)
        ordinary.forEach { assertEquals(3L, it.value) }
        assertEquals((distinctAttributeSets - ordinary.size) * 3L, overflow.value)
    }

    @Test
    fun `non finite doubles do not consume cardinality slots`() {
        val view = View(selector = InstrumentSelector(), cardinalityLimit = 2)
        val storage = storage(view = view)

        storage.recordDouble(Double.NaN, attributes("id" to "a"), FakeContext())
        storage.recordDouble(Double.POSITIVE_INFINITY, attributes("id" to "a"), FakeContext())
        storage.recordLong(3, attributes("id" to "b"), FakeContext())
        storage.recordLong(4, attributes("id" to "c"), FakeContext())

        val points = storage.collectPoints()
        assertEquals(2, points.size)
        assertEquals(3L, points.single { it.attributes["id"] == "b" }.value)
        val overflow = points.single { it.attributes["otel.metric.overflow"] == true }
        assertEquals(4L, overflow.value)
    }

    @Test
    fun `drop storage is disabled and collects no points`() {
        val storage = storage(aggregation = Aggregation.Drop)

        assertFalse(storage.isEnabled)
        storage.recordLong(1, AttributesModel(), FakeContext())

        val data = storage.collect(FakeResource(), FakeInstrumentationScopeInfo(), 100).data
        assertTrue(data.points.isEmpty())
    }

    @Test
    fun `explicit histogram collection returns bucket counts and temporality`() {
        val storage = storage(
            aggregation = Aggregation.ExplicitBucketHistogram(
                boundaries = listOf(5.0, 10.0),
            ),
            temporality = AggregationTemporality.DELTA,
            kind = InstrumentKind.HISTOGRAM,
            valueType = InstrumentValueType.DOUBLE,
        )

        storage.recordDouble(3.0, AttributesModel(), FakeContext())
        storage.recordDouble(7.0, AttributesModel(), FakeContext())
        storage.recordDouble(12.0, AttributesModel(), FakeContext())

        val data = assertIs<HistogramData>(
            storage.collect(FakeResource(), FakeInstrumentationScopeInfo(), 100).data
        )
        val point = data.points.single()
        assertEquals(listOf(5.0, 10.0), point.boundaries)
        assertEquals(listOf(1L, 1L, 1L), point.counts)
        assertEquals(AggregationTemporality.DELTA, data.aggregationTemporality)
    }

    @Test
    fun `exponential histogram collection returns bucket counts and temporality`() {
        val storage = storage(
            aggregation = Aggregation.Base2ExponentialBucketHistogram(maxScale = 0),
            temporality = AggregationTemporality.CUMULATIVE,
            kind = InstrumentKind.HISTOGRAM,
            valueType = InstrumentValueType.DOUBLE,
        )

        storage.recordDouble(2.0, AttributesModel(), FakeContext())
        storage.recordDouble(4.0, AttributesModel(), FakeContext())
        storage.recordDouble(-2.0, AttributesModel(), FakeContext())

        val data = assertIs<ExponentialHistogramData>(
            storage.collect(FakeResource(), FakeInstrumentationScopeInfo(), 100).data
        )
        val point = data.points.single()
        assertEquals(0, point.scale)
        assertEquals(3L, point.count)
        assertEquals(0, point.positiveBuckets.offset)
        assertEquals(listOf(1L, 1L), point.positiveBuckets.bucketCounts)
        assertEquals(0, point.negativeBuckets.offset)
        assertEquals(listOf(1L), point.negativeBuckets.bucketCounts)
        assertEquals(AggregationTemporality.CUMULATIVE, data.aggregationTemporality)
    }

    @Test
    fun `observable descriptors are rejected`() {
        for (kind in listOf(
            InstrumentKind.OBSERVABLE_COUNTER,
            InstrumentKind.OBSERVABLE_UP_DOWN_COUNTER,
            InstrumentKind.OBSERVABLE_GAUGE,
        )) {
            val instrument = InstrumentDescriptor(
                name = "requests",
                unit = null,
                description = null,
                kind = kind,
                valueType = InstrumentValueType.LONG,
            )
            assertFailsWith<IllegalArgumentException>(kind.name) {
                AggregatingMetricStorage(
                    descriptor = MetricDescriptor.create(instrument, view = null),
                    aggregation = Aggregation.Sum,
                    temporality = AggregationTemporality.CUMULATIVE,
                    clock = FakeClock(time = 1),
                )
            }
        }
    }

    @Test
    fun `failing clock read keeps the previous last value sample timestamp`() {
        val clock = object : Clock {
            var time: Long = 1
            var failing: Boolean = false
            override fun now(): Long {
                if (failing) {
                    throw IllegalStateException("clock failed")
                }
                return time
            }
        }
        val storage = storage(
            aggregation = Aggregation.LastValue,
            temporality = AggregationTemporality.CUMULATIVE,
            clock = clock,
        )

        clock.time = 10
        storage.recordLong(1, AttributesModel(), FakeContext())
        clock.time = 20
        storage.recordLong(2, AttributesModel(), FakeContext())
        clock.time = 30
        clock.failing = true
        assertFailsWith<IllegalStateException> {
            storage.recordLong(3, AttributesModel(), FakeContext())
        }

        val point = storage.collectGaugePoints(timestamp = 100).single()
        assertEquals(2L, point.value)
        assertEquals(20L, point.epochNanos)
    }

    private fun storage(
        aggregation: Aggregation = Aggregation.Sum,
        temporality: AggregationTemporality = AggregationTemporality.CUMULATIVE,
        view: View? = null,
        clock: Clock = FakeClock(time = 1),
        kind: InstrumentKind = InstrumentKind.COUNTER,
        valueType: InstrumentValueType = InstrumentValueType.LONG,
    ): AggregatingMetricStorage {
        val instrument = InstrumentDescriptor(
            name = "requests",
            unit = null,
            description = null,
            kind = kind,
            valueType = valueType,
        )
        return AggregatingMetricStorage(
            descriptor = MetricDescriptor.create(instrument, view),
            aggregation = aggregation,
            temporality = temporality,
            clock = clock,
        )
    }

    private fun AggregatingMetricStorage.collectPoints(timestamp: Long = 100) =
        (collect(FakeResource(), FakeInstrumentationScopeInfo(), timestamp).data as SumData.LongSumData)
            .points

    private fun AggregatingMetricStorage.collectGaugePoints(timestamp: Long = 100) =
        (
            collect(FakeResource(), FakeInstrumentationScopeInfo(), timestamp).data
                as GaugeData.LongGaugeData
            ).points

    private fun attributes(vararg pairs: Pair<String, Any>): AttributesModel =
        AttributesModel(
            attrs = pairs.associate { (key, value) ->
                key to AttributeValue.fromPublic(value)
            }.toMutableMap(),
        )
}
