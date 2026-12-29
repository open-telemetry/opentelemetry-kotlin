package io.opentelemetry.kotlin.metrics.view

import io.opentelemetry.kotlin.FakeInstrumentationScopeInfo
import io.opentelemetry.kotlin.error.FakeSdkErrorHandler
import io.opentelemetry.kotlin.error.SdkErrorSeverity
import io.opentelemetry.kotlin.metrics.MetricDescriptor
import io.opentelemetry.kotlin.metrics.aggregation.Aggregation
import io.opentelemetry.kotlin.metrics.export.DefaultAggregation
import io.opentelemetry.kotlin.metrics.export.FakeMetricReader
import io.opentelemetry.kotlin.metrics.export.MetricReader
import io.opentelemetry.kotlin.metrics.instrument.InstrumentDescriptor
import io.opentelemetry.kotlin.metrics.instrument.InstrumentKind
import io.opentelemetry.kotlin.metrics.instrument.InstrumentValueType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertSame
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
        val compatible = all.copy(aggregation = Aggregation.Sum)
        val incompatible = all.copy(aggregation = Aggregation.LastValue)
        val registry = ViewRegistry(listOf(compatible, incompatible), handler)

        val views = registry.findViews(instrument, scope)

        assertEquals(listOf(compatible), views)
        val warning = handler.apiMisuses.single()
        assertEquals(SdkErrorSeverity.WARNING, warning.severity)
        assertEquals(
            "Ignoring View with aggregation 'last_value' because it is incompatible " +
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
        fun `resolves the default descriptor when no view matches`() {
            val registry = ViewRegistry(listOf(View(InstrumentSelector(meterName = "other"))))

            val descriptor = registry.resolveMetricDescriptors(instrument, scope).single()

            assertEquals(MetricDescriptor.create(instrument, view = null), descriptor)
        }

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
        fun `drops views with aggregation strategy DROP`() {
            val drop = all.copy(aggregation = Aggregation.Drop)
            val sum = all.copy(aggregation = Aggregation.Sum)
            val registry = ViewRegistry(listOf(drop, sum))

            val descriptor = registry.resolveMetricDescriptors(instrument, scope).single()

            assertEquals(sum, descriptor.view)
        }

        @Test
        fun `returns no descriptors when only DROP views match`() {
            val drop = all.copy(aggregation = Aggregation.Drop)
            val registry = ViewRegistry(listOf(drop))

            val descriptors = registry.resolveMetricDescriptors(instrument, scope)

            assertTrue(descriptors.isEmpty())
        }

        @Test
        fun `same stream name with different units does not warn across scopes`() {
            val handler = FakeSdkErrorHandler()
            val registry = ViewRegistry(listOf(all), handler)
            val other = InstrumentDescriptor(
                name = instrument.name,
                unit = "s",
                description = instrument.description,
                kind = instrument.kind,
                valueType = instrument.valueType,
            )

            registry.resolveMetricDescriptors(instrument, scope)
            registry.resolveMetricDescriptors(other, FakeInstrumentationScopeInfo(name = "other"))

            assertFalse(handler.hasErrors())
        }

        @Test
        fun `reports the error and uses the instrument default when the reader throws`() {
            val handler = FakeSdkErrorHandler()
            val failure = IllegalStateException("reader default failed")
            val registry = ViewRegistry(
                views = listOf(all, all.copy(aggregation = Aggregation.Sum)),
                sdkErrorHandler = handler,
                registeredReaders = listOf(reader { throw failure }),
            )

            registry.resolveMetricDescriptors(instrument, scope)

            val error = handler.userCodeErrors.single()
            assertEquals("MetricReader.defaultAggregation failed", error.message)
            assertSame(failure, error.cause)
            assertTrue(handler.apiMisuses.single().message.contains("for metric reader 1."))
        }

        @Test
        fun `checks conflicts using the instrument default when a View selects DEFAULT and the reader selects DROP`() {
            val handler = FakeSdkErrorHandler()
            var readerDefaultCalls = 0
            val dropReader = reader {
                readerDefaultCalls++
                DefaultAggregation.DROP
            }
            val registry = ViewRegistry(
                views = listOf(all.copy(aggregation = Aggregation.Default), all.copy(aggregation = Aggregation.Sum)),
                sdkErrorHandler = handler,
                registeredReaders = listOf(dropReader),
            )

            registry.resolveMetricDescriptors(instrument, scope)

            assertEquals(0, readerDefaultCalls)
            assertTrue(handler.apiMisuses.single().message.contains("for metric reader 1."))
        }

        @Test
        fun `does not warn when two views resolve to identical streams`() {
            val handler = FakeSdkErrorHandler()
            // LAST_VALUE is incompatible with a histogram, so the first View falls back
            // to the same explicit bucket histogram aggregation as the second View.
            val registry = ViewRegistry(
                views = listOf(all, all.copy(aggregation = Aggregation.ExplicitBucketHistogram())),
                sdkErrorHandler = handler,
                registeredReaders = listOf(reader { DefaultAggregation.LAST_VALUE }),
            )

            registry.resolveMetricDescriptors(instrument, scope)

            assertFalse(handler.hasErrors())
        }

        @Test
        fun `warns when two views resolve to streams with the same name and different aggregations`() {
            val handler = FakeSdkErrorHandler()
            // The first View falls back to an explicit bucket histogram, while the second uses SUM.
            val registry = ViewRegistry(
                views = listOf(all, all.copy(aggregation = Aggregation.Sum)),
                sdkErrorHandler = handler,
                registeredReaders = listOf(reader { DefaultAggregation.LAST_VALUE }),
            )

            registry.resolveMetricDescriptors(instrument, scope)

            val warning = handler.apiMisuses.single()
            assertEquals(SdkErrorSeverity.WARNING, warning.severity)
            assertTrue(warning.message.contains("for metric reader 1."))
        }

        @Test
        fun `warns once when a named view produces conflicting streams in the same scope`() {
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
            assertTrue(warning.message.contains("Metric stream 'duration' has conflicting descriptors"))
        }

        @Test
        fun `warns once when separate views produce conflicting streams with the same name`() {
            val handler = FakeSdkErrorHandler()
            val gauge = InstrumentDescriptor("queue.wait", "ms", null, InstrumentKind.GAUGE, InstrumentValueType.LONG)
            val counter =
                InstrumentDescriptor("queue.bytes", "By", null, InstrumentKind.UP_DOWN_COUNTER, InstrumentValueType.LONG)
            val gaugeView = View(InstrumentSelector(name = gauge.name), name = "queue.metric")
            val counterView = View(InstrumentSelector(name = counter.name), name = "queue.metric")
            val registry = ViewRegistry(listOf(gaugeView, counterView), handler)

            val gaugeStream = registry.resolveMetricDescriptors(gauge, scope).single()
            val counterStream = registry.resolveMetricDescriptors(counter, scope).single() // Warn once
            registry.resolveMetricDescriptors(counter, scope) // Second call doesn't warn

            assertEquals("queue.metric", gaugeStream.name)
            assertEquals("queue.metric", counterStream.name)
            assertEquals(gaugeView, gaugeStream.view)
            assertEquals(counterView, counterStream.view)
            val warning = handler.apiMisuses.single()
            assertEquals(SdkErrorSeverity.WARNING, warning.severity)
            assertTrue(warning.message.contains("Metric stream 'queue.metric' has conflicting descriptors"))
        }

        @Test
        fun `warns only for the reader with a conflicting default aggregation`() {
            val handler = FakeSdkErrorHandler()
            val registry = ViewRegistry(
                views = listOf(all, all.copy(aggregation = Aggregation.Sum)),
                sdkErrorHandler = handler,
                registeredReaders = listOf(
                    reader { DefaultAggregation.SUM },
                    reader { DefaultAggregation.EXPLICIT_BUCKET_HISTOGRAM },
                    reader { DefaultAggregation.DROP },
                ),
            )

            registry.resolveMetricDescriptors(instrument, scope)
            registry.resolveMetricDescriptors(instrument, scope)

            val warning = handler.apiMisuses.single()
            assertEquals(SdkErrorSeverity.WARNING, warning.severity)
            assertTrue(warning.message.contains("for metric reader 2."))
        }

        private fun reader(defaultAggregation: () -> DefaultAggregation): MetricReader =
            object : MetricReader by FakeMetricReader() {
                override fun defaultAggregation(instrumentKind: InstrumentKind): DefaultAggregation = defaultAggregation()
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
