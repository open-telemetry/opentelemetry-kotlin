package io.opentelemetry.kotlin.metrics

import io.opentelemetry.kotlin.error.FakeSdkErrorHandler
import io.opentelemetry.kotlin.error.SdkErrorSeverity
import io.opentelemetry.kotlin.metrics.export.FakeMetricReader
import io.opentelemetry.kotlin.metrics.export.MetricReader
import io.opentelemetry.kotlin.metrics.instrument.InstrumentDescriptor
import io.opentelemetry.kotlin.metrics.instrument.InstrumentKind
import io.opentelemetry.kotlin.metrics.instrument.InstrumentValueType
import io.opentelemetry.kotlin.metrics.view.InstrumentSelector
import io.opentelemetry.kotlin.metrics.view.View
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertSame
import kotlin.test.assertTrue

internal class MetricDescriptorTest {

    @Test
    fun `uses instrument name and description when the view omits them`() {
        val descriptor = MetricDescriptor.create(
            sourceInstrument = instrument,
            view = view(),
        )

        assertEquals(instrument.name, descriptor.name)
        assertEquals(instrument.description, descriptor.description)
    }

    @Test
    fun `uses name and description configured by the view`() {
        val descriptor = MetricDescriptor.create(
            sourceInstrument = instrument,
            view = view(name = "view-name", description = "view-description"),
        )

        assertEquals("view-name", descriptor.name)
        assertEquals("view-description", descriptor.description)
    }

    @Test
    fun `selector does not participate in resolved descriptor equality`() {
        val first = MetricDescriptor.create(
            sourceInstrument = instrument,
            view = view(selector = InstrumentSelector(name = "instrument-*")),
        )
        val second = MetricDescriptor.create(
            sourceInstrument = instrument,
            view = view(selector = InstrumentSelector(name = "instrument-name")),
        )

        assertEquals(first, second)
        assertEquals(first.hashCode(), second.hashCode())
    }

    @Test
    fun `metric name comparison is case insensitive`() {
        val first = MetricDescriptor.create(
            sourceInstrument = instrument,
            view = view(name = "http.server.request.duration"),
        )
        val second = MetricDescriptor.create(
            sourceInstrument = instrument,
            view = view(name = "HTTP.SERVER.REQUEST.DURATION"),
        )

        assertEquals(first, second)
        assertEquals(first.hashCode(), second.hashCode())
    }

    @Test
    fun `null and empty descriptions are equivalent`() {
        val nullDescription = InstrumentDescriptor(
            name = instrument.name,
            unit = instrument.unit,
            description = null,
            kind = instrument.kind,
            valueType = instrument.valueType,
        )
        val emptyDescription = InstrumentDescriptor(
            name = instrument.name,
            unit = instrument.unit,
            description = "",
            kind = instrument.kind,
            valueType = instrument.valueType,
        )

        listOf(null, view()).forEach { view ->
            val first = MetricDescriptor.create(sourceInstrument = nullDescription, view = view)
            val second = MetricDescriptor.create(sourceInstrument = emptyDescription, view = view)

            assertEquals(null, first.description)
            assertEquals("", second.description)
            assertEquals(first, second)
            assertEquals(first.hashCode(), second.hashCode())
        }
    }

    @Test
    fun `invalid cardinality limit falls back to the SDK default`() {
        listOf(0, -1).forEach { invalidLimit ->
            val descriptor = MetricDescriptor.create(
                sourceInstrument = instrument,
                view = view(cardinalityLimit = invalidLimit),
            )

            assertEquals(MetricStorage.DEFAULT_MAX_CARDINALITY, descriptor.cardinalityLimit)
        }
    }

    @Test
    fun `descriptor gives a valid view limit precedence over the reader default`() {
        val descriptor = MetricDescriptor.create(
            instrument,
            view(cardinalityLimit = 10),
            reader = reader { 123 },
        )
        assertEquals(10, descriptor.cardinalityLimit)
    }

    @Test
    fun `descriptor uses the reader default when the view omits a valid limit`() {
        listOf(null, 0, -1).forEach { limit ->
            val descriptor = MetricDescriptor.create(
                instrument,
                view(cardinalityLimit = limit),
                reader = reader { 123 },
            )
            assertEquals(123, descriptor.cardinalityLimit)
        }
    }

    @Test
    fun `descriptor without a view uses the reader default then the SDK default`() {
        val descriptor = MetricDescriptor.create(instrument, null, reader = reader { 123 })
        assertEquals(123, descriptor.cardinalityLimit)
        assertEquals(2_000, MetricDescriptor.create(instrument, null).cardinalityLimit)
    }

    @Test
    fun `reader defaults to 2000 for every instrument kind`() {
        val reader = FakeMetricReader()
        val errors = FakeSdkErrorHandler()
        InstrumentKind.entries.forEach { kind ->
            assertEquals(2_000, reader.defaultCardinalityLimit(kind))
            val descriptor = MetricDescriptor.create(instrument(kind), null, reader = reader, sdkErrorHandler = errors)
            assertEquals(2_000, descriptor.cardinalityLimit)
        }
        assertTrue(errors.errors.isEmpty())
    }

    @Test
    fun `reader limit is selected by instrument kind`() {
        val reader = reader { kind -> 100 + kind.ordinal }
        val errors = FakeSdkErrorHandler()
        InstrumentKind.entries.forEach { kind ->
            val descriptor = MetricDescriptor.create(instrument(kind), null, reader = reader, sdkErrorHandler = errors)
            assertEquals(100 + kind.ordinal, descriptor.cardinalityLimit)
        }
        assertTrue(errors.errors.isEmpty())
    }

    @Test
    fun `non-positive reader limits are reported and fall back to 2000`() {
        listOf(0, -1, Int.MIN_VALUE).forEach { limit ->
            val errors = FakeSdkErrorHandler()
            val descriptor = MetricDescriptor.create(instrument, view(), reader = reader { limit }, sdkErrorHandler = errors)
            assertEquals(2_000, descriptor.cardinalityLimit)
            assertEquals("MetricReader.defaultCardinalityLimit", errors.apiMisuses.single().api)
            assertEquals(SdkErrorSeverity.WARNING, errors.apiMisuses.single().severity)
        }
    }

    @Test
    fun `throwing reader limit is reported and falls back to 2000`() {
        val failure = IllegalStateException("reader failed")
        val errors = FakeSdkErrorHandler()
        val descriptor = MetricDescriptor.create(instrument, null, reader = reader { throw failure }, sdkErrorHandler = errors)
        assertEquals(2_000, descriptor.cardinalityLimit)
        assertSame(failure, errors.userCodeErrors.single().cause)
    }

    @Test
    fun `valid view limit bypasses the reader callback`() {
        val errors = FakeSdkErrorHandler()
        val descriptor = MetricDescriptor.create(
            instrument,
            view(cardinalityLimit = 10),
            reader = reader { error("Reader must not be called") },
            sdkErrorHandler = errors,
        )
        assertEquals(10, descriptor.cardinalityLimit)
        assertTrue(errors.errors.isEmpty())
    }

    private fun instrument(kind: InstrumentKind): InstrumentDescriptor = InstrumentDescriptor(
        instrument.name,
        instrument.unit,
        instrument.description,
        kind,
        instrument.valueType,
    )

    private fun reader(limit: (InstrumentKind) -> Int): MetricReader = object : MetricReader by FakeMetricReader() {
        override fun defaultCardinalityLimit(instrumentKind: InstrumentKind): Int = limit(instrumentKind)
    }

    private fun view(
        selector: InstrumentSelector = InstrumentSelector(name = "*"),
        name: String? = null,
        description: String? = null,
        cardinalityLimit: Int? = null,
    ): View = View(
        selector = selector,
        name = name,
        description = description,
        cardinalityLimit = cardinalityLimit,
    )

    private companion object {
        val instrument = InstrumentDescriptor(
            name = "instrument-name",
            unit = "ms",
            description = "instrument-description",
            kind = InstrumentKind.HISTOGRAM,
            valueType = InstrumentValueType.DOUBLE,
        )
    }
}
