package io.opentelemetry.kotlin.metrics

import io.opentelemetry.kotlin.FakeInstrumentationScopeInfo
import io.opentelemetry.kotlin.attributes.AttributeValue
import io.opentelemetry.kotlin.attributes.AttributesModel
import io.opentelemetry.kotlin.context.FakeContext
import io.opentelemetry.kotlin.metrics.aggregation.Aggregation
import io.opentelemetry.kotlin.metrics.data.AggregationTemporality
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
import kotlin.test.assertFalse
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
    fun `cumulative collection retains previous measurements`() {
        val storage = storage(temporality = AggregationTemporality.CUMULATIVE)

        storage.recordLong(1, AttributesModel(), FakeContext())
        assertEquals(1L, storage.collectPoints(timestamp = 10).single().value)
        storage.recordLong(2, AttributesModel(), FakeContext())
        val second = storage.collectPoints(timestamp = 20).single()

        assertEquals(3L, second.value)
        assertEquals(0L, second.startEpochNanos)
        assertEquals(20L, second.epochNanos)
    }

    @Test
    fun `cardinality overflow uses the synthetic attribute set`() {
        val view = View(selector = InstrumentSelector(), cardinalityLimit = 1)
        val storage = storage(view = view)

        storage.recordLong(1, attributes("id" to "a"), FakeContext())
        storage.recordLong(2, attributes("id" to "b"), FakeContext())

        val points = storage.collectPoints()
        assertEquals(2, points.size)
        val overflow = points.single { it.attributes["otel.metric.overflow"] == true }
        assertEquals(2L, overflow.value)
        assertTrue(points.any { it.attributes["id"] == "a" })
    }

    @Test
    fun `drop storage is disabled and collects no points`() {
        val storage = storage(aggregation = Aggregation.Drop)

        assertFalse(storage.isEnabled)
        storage.recordLong(1, AttributesModel(), FakeContext())

        val data = storage.collect(FakeResource(), FakeInstrumentationScopeInfo(), 100).data
        assertTrue(data.points.isEmpty())
    }

    private fun storage(
        aggregation: Aggregation = Aggregation.Sum,
        temporality: AggregationTemporality = AggregationTemporality.CUMULATIVE,
        view: View? = null,
    ): AggregatingMetricStorage {
        val instrument = InstrumentDescriptor(
            name = "requests",
            unit = null,
            description = null,
            kind = InstrumentKind.COUNTER,
            valueType = InstrumentValueType.LONG,
        )
        return AggregatingMetricStorage(
            descriptor = MetricDescriptor.create(instrument, view),
            aggregation = aggregation,
            valueType = InstrumentValueType.LONG,
            temporality = temporality,
        )
    }

    private fun AggregatingMetricStorage.collectPoints(timestamp: Long = 100) =
        (collect(FakeResource(), FakeInstrumentationScopeInfo(), timestamp).data as SumData.LongSumData)
            .points

    private fun attributes(vararg pairs: Pair<String, Any>): AttributesModel =
        AttributesModel(
            attrs = pairs.associate { (key, value) ->
                key to AttributeValue.fromPublic(value)
            }.toMutableMap(),
        )
}
