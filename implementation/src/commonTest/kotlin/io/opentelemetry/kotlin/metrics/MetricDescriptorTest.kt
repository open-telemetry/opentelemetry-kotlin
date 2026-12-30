package io.opentelemetry.kotlin.metrics

import io.opentelemetry.kotlin.attributes.AttributesModel
import io.opentelemetry.kotlin.metrics.instrument.Advice
import io.opentelemetry.kotlin.metrics.instrument.InstrumentDescriptor
import io.opentelemetry.kotlin.metrics.instrument.InstrumentKind
import io.opentelemetry.kotlin.metrics.instrument.InstrumentValueType
import io.opentelemetry.kotlin.metrics.view.AttributesProcessor
import io.opentelemetry.kotlin.metrics.view.InstrumentSelector
import io.opentelemetry.kotlin.metrics.view.View
import kotlin.test.Test
import kotlin.test.assertEquals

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
    fun `keeps all attributes when advice is absent`() {
        val attributes = attributes()

        val descriptor = MetricDescriptor.create(instrument, view = null)

        assertEquals(
            mapOf("method" to "GET", "route" to "/orders"),
            descriptor.attributesProcessor.process(attributes).attributes,
        )
    }

    @Test
    fun `drops all attributes when advice is empty`() {
        val instrument = instrumentDescriptor(Advice.Attributes(emptySet()))
        val attributes = attributes()

        val descriptor = MetricDescriptor.create(instrument, view = null)

        assertEquals(emptyMap(), descriptor.attributesProcessor.process(attributes).attributes)
    }

    @Test
    fun `uses instrument advice for attribute filtering when no view configures an allow-list`() {
        val instrument = instrumentDescriptor(Advice.Attributes(setOf("method")))
        val attributes = attributes()

        val withoutView = MetricDescriptor.create(instrument, view = null)
        val withUnconfiguredView = MetricDescriptor.create(instrument, view = view())

        val expected = mapOf("method" to "GET")
        assertEquals(expected, withoutView.attributesProcessor.process(attributes).attributes)
        assertEquals(expected, withUnconfiguredView.attributesProcessor.process(attributes).attributes)
    }

    @Test
    fun `uses the view allow-list even when it is empty`() {
        val instrument = instrumentDescriptor(Advice.Attributes(setOf("method")))
        val attributes = attributes()
        val view = View(InstrumentSelector(), attributesProcessor = AttributesProcessor.AllowList(setOf("route")))
        val emptyView = view.copy(attributesProcessor = AttributesProcessor.AllowList(emptySet()))

        val withView = MetricDescriptor.create(instrument, view)
        val withEmptyView = MetricDescriptor.create(instrument, emptyView)

        assertEquals(mapOf("route" to "/orders"), withView.attributesProcessor.process(attributes).attributes)
        assertEquals(emptyMap(), withEmptyView.attributesProcessor.process(attributes).attributes)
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
        val instrument = instrumentDescriptor(Advice.Empty)

        fun instrumentDescriptor(advice: Advice) = InstrumentDescriptor(
            name = "instrument-name",
            unit = "ms",
            description = "instrument-description",
            kind = InstrumentKind.HISTOGRAM,
            valueType = InstrumentValueType.DOUBLE,
            advice = advice,
        )

        fun attributes() = AttributesModel().apply {
            setStringAttribute("method", "GET")
            setStringAttribute("route", "/orders")
        }
    }
}
