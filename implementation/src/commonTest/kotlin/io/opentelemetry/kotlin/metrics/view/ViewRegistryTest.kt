package io.opentelemetry.kotlin.metrics.view

import io.opentelemetry.kotlin.FakeInstrumentationScopeInfo
import io.opentelemetry.kotlin.error.FakeSdkErrorHandler
import io.opentelemetry.kotlin.error.SdkErrorSeverity
import io.opentelemetry.kotlin.init.ViewAggregation
import io.opentelemetry.kotlin.metrics.MetricDescriptor
import io.opentelemetry.kotlin.metrics.aggregation.Aggregation
import io.opentelemetry.kotlin.metrics.instrument.InstrumentDescriptor
import io.opentelemetry.kotlin.metrics.instrument.InstrumentKind
import io.opentelemetry.kotlin.metrics.instrument.InstrumentValueType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

internal class ViewRegistryTest {

    private fun selects(
        selector: InstrumentSelector,
        instrument: InstrumentDescriptor = ViewRegistryTest.instrument,
        scope: FakeInstrumentationScopeInfo = ViewRegistryTest.scope,
    ): Boolean = ViewRegistry(listOf(View(selector))).findViews(instrument, scope).isNotEmpty()

    @Test
    fun `returns every matching view in registration order`() {
        val renamed = View(InstrumentSelector(name = "http.server.duration"), name = "renamed")
        val other = View(InstrumentSelector(meterName = "other"))
        val registry = ViewRegistry(listOf(renamed, other, all))

        assertEquals(listOf(renamed, all), registry.findViews(instrument, scope))
        assertEquals(listOf(renamed, other, all), registry.findViews(instrument, FakeInstrumentationScopeInfo(name = "other")))
    }

    @Test
    fun `returns compatible views and warns when skipping incompatible views`() {
        val handler = FakeSdkErrorHandler()
        val compatible = all.copy(aggregation = Aggregation.Configured(ViewAggregation.SUM))
        val incompatible = all.copy(aggregation = Aggregation.Configured(ViewAggregation.LAST_VALUE))
        val registry = ViewRegistry(listOf(compatible, incompatible), handler)

        val views = registry.findViews(instrument, scope)

        assertEquals(listOf(compatible), views)
        val warning = handler.apiMisuses.single()
        assertEquals(SdkErrorSeverity.WARNING, warning.severity)
        assertEquals(
            "Ignoring View with aggregation 'LAST_VALUE' because it is incompatible " +
                "with instrument 'http.server.duration' of kind 'HISTOGRAM'.",
            warning.message,
        )
    }

    @Test
    fun `returns no views when nothing matches`() {
        val registry = ViewRegistry(listOf(View(InstrumentSelector(name = "other"))))

        assertTrue(registry.findViews(instrument, scope).isEmpty())
    }

    @Test
    fun `registration is fixed at construction`() {
        val views = mutableListOf(all)
        val registry = ViewRegistry(views)
        views.clear()

        assertEquals(listOf(all), registry.findViews(instrument, scope))
    }

    @Test
    fun `selector without criteria matches every instrument`() {
        assertTrue(selects(InstrumentSelector()))
        assertTrue(selects(InstrumentSelector(name = "*")))
    }

    @Test
    fun `name supports wildcards and ignores case`() {
        listOf(
            "http.server.duration",
            "HTTP.Server.Duration",
            "http.*",
            "*.duration",
            "*server*",
            "h*r*n",
            "http.server.duratio?",
            "????.server.duration",
            "http***duration",
            "***",
            "*?",
            "http.server.duration*",
        ).forEach { pattern ->
            assertTrue(selects(InstrumentSelector(name = pattern)), pattern)
        }
        listOf(
            "",
            "http",
            "http.server",
            "*.size",
            "http.server.duration?",
            "?http.server.duration",
            "http***size",
            "*duration?",
            "http.+",
        ).forEach { pattern ->
            assertFalse(selects(InstrumentSelector(name = pattern)), pattern)
        }
    }

    @Test
    fun `other criteria must equal the instrument or meter value exactly`() {
        val everything = InstrumentSelector(
            kind = InstrumentKind.HISTOGRAM,
            unit = "ms",
            meterName = "meter",
            meterVersion = "1.0",
            meterSchemaUrl = "https://schema",
        )
        assertTrue(selects(everything))

        listOf(
            InstrumentSelector(unit = "MS"),
            InstrumentSelector(unit = "s"),
            InstrumentSelector(meterName = "other"),
            InstrumentSelector(meterVersion = "2.0"),
            InstrumentSelector(meterSchemaUrl = "https://other"),
        ).forEach { selector ->
            assertFalse(selects(selector), "$selector")
        }
    }

    @Test
    fun `criteria are additive`() {
        assertFalse(selects(InstrumentSelector(name = "http.*", meterName = "other")))
    }

    @Test
    fun `empty unit matches instruments without a unit`() {
        fun histogram(unit: String?) = InstrumentDescriptor(
            name = "bare",
            unit = unit,
            description = null,
            kind = InstrumentKind.HISTOGRAM,
            valueType = InstrumentValueType.DOUBLE,
        )

        assertTrue(selects(InstrumentSelector(unit = ""), histogram(unit = null)))
        assertTrue(selects(InstrumentSelector(unit = ""), histogram(unit = "")))
        assertFalse(selects(InstrumentSelector(unit = ""), histogram(unit = "ms")))
    }

    @Test
    fun `set criteria do not match absent values`() {
        val bare = InstrumentDescriptor(
            name = "bare",
            unit = null,
            description = null,
            kind = InstrumentKind.HISTOGRAM,
            valueType = InstrumentValueType.DOUBLE,
        )
        val bareScope = FakeInstrumentationScopeInfo(version = null, schemaUrl = null)

        assertFalse(selects(InstrumentSelector(unit = "ms"), bare, bareScope))
        assertFalse(selects(InstrumentSelector(meterVersion = "1.0"), bare, bareScope))
        assertFalse(selects(InstrumentSelector(meterSchemaUrl = "https://schema"), bare, bareScope))
    }

    class ResolveMetricDescriptors {
        @Test
        fun `resolves a separate MetricDescriptor for each matching view in given order`() {
            val renamed = View(InstrumentSelector(name = instrument.name), name = "duration")
            val other = View(InstrumentSelector(meterName = "other"))
            val limited = all.copy(cardinalityLimit = 10)
            val registry = ViewRegistry(listOf(renamed, other, limited))

            val descriptors = registry.resolveMetricDescriptors(instrument, scope)

            assertEquals(listOf(renamed, limited), descriptors.map { it.view })
            assertEquals(listOf("duration", instrument.name), descriptors.map { it.name })
            assertEquals(10, descriptors.last().cardinalityLimit)
        }

        @Test
        fun `resolves the default descriptor when no view matches`() {
            val registry = ViewRegistry(listOf(View(InstrumentSelector(meterName = "other"))))

            val descriptor = registry.resolveMetricDescriptors(instrument, scope).single()

            assertEquals(MetricDescriptor.create(instrument, view = null), descriptor)
        }

        @Test
        fun `drops views with aggregation strategy DROP`() {
            val drop = all.copy(aggregation = Aggregation.Configured(ViewAggregation.DROP))
            val sum = all.copy(aggregation = Aggregation.Configured(ViewAggregation.SUM))
            val registry = ViewRegistry(listOf(drop, sum))

            val descriptor = registry.resolveMetricDescriptors(instrument, scope).single()

            assertEquals(sum, descriptor.view)
        }

        @Test
        fun `warns once when a named view matches distinct instruments`() {
            val handler = FakeSdkErrorHandler()
            val registry = ViewRegistry(listOf(all.copy(name = "duration")), handler)
            val other = InstrumentDescriptor(
                name = "http.client.duration",
                unit = "ms",
                description = null,
                kind = InstrumentKind.HISTOGRAM,
                valueType = InstrumentValueType.DOUBLE,
            )

            val first = registry.resolveMetricDescriptors(instrument, scope)
            // Resolving the same instrument in the same scope again should not trigger a warning.
            registry.resolveMetricDescriptors(instrument, scope)
            val hadErrorsBeforeConflict = handler.hasErrors()
            val second = registry.resolveMetricDescriptors(other, scope)
            registry.resolveMetricDescriptors(other, scope)

            assertEquals("duration", first.single().name)
            assertFalse(hadErrorsBeforeConflict)
            assertEquals("duration", second.single().name)
            val warning = handler.apiMisuses.single()
            assertEquals(SdkErrorSeverity.WARNING, warning.severity)
            assertTrue(warning.message.contains("duration"))
        }

        @Test
        fun `unnamed views do not warn across meters`() {
            val handler = FakeSdkErrorHandler()
            val registry = ViewRegistry(listOf(all), handler)

            registry.resolveMetricDescriptors(instrument, scope)
            registry.resolveMetricDescriptors(instrument, FakeInstrumentationScopeInfo(name = "other"))

            assertFalse(handler.hasErrors())
        }

        @Test
        fun `dropped views do not warn across meters`() {
            val handler = FakeSdkErrorHandler()
            val drop = all.copy(name = "ignored", aggregation = Aggregation.Configured(ViewAggregation.DROP))
            val registry = ViewRegistry(listOf(drop), handler)

            registry.resolveMetricDescriptors(instrument, scope)
            registry.resolveMetricDescriptors(instrument, FakeInstrumentationScopeInfo(name = "other"))

            assertFalse(handler.hasErrors())
        }
    }

    private companion object {
        val scope = FakeInstrumentationScopeInfo(name = "meter", version = "1.0", schemaUrl = "https://schema")
        val instrument = InstrumentDescriptor(
            name = "http.server.duration",
            unit = "ms",
            description = null,
            kind = InstrumentKind.HISTOGRAM,
            valueType = InstrumentValueType.DOUBLE,
        )
        val all = View(InstrumentSelector(name = "*"))
    }
}
