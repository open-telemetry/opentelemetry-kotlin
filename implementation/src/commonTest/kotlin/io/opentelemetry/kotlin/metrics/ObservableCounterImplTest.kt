package io.opentelemetry.kotlin.metrics

import io.opentelemetry.kotlin.ExperimentalApi
import io.opentelemetry.kotlin.attributes.AttributesModel
import io.opentelemetry.kotlin.behavior.AttributeLimitsBehavior
import io.opentelemetry.kotlin.error.FakeSdkErrorHandler
import io.opentelemetry.kotlin.error.NoopSdkErrorHandler
import io.opentelemetry.kotlin.init.config.MetricsConfig
import io.opentelemetry.kotlin.metrics.aggregation.Aggregation
import io.opentelemetry.kotlin.metrics.instrument.InstrumentDescriptor
import io.opentelemetry.kotlin.metrics.instrument.InstrumentKind
import io.opentelemetry.kotlin.metrics.instrument.InstrumentValueType
import io.opentelemetry.kotlin.metrics.view.InstrumentSelector
import io.opentelemetry.kotlin.metrics.view.View
import io.opentelemetry.kotlin.metrics.view.ViewRegistry
import io.opentelemetry.kotlin.resource.ResourceImpl
import kotlin.test.BeforeTest
import kotlin.test.Test

@OptIn(ExperimentalApi::class)
internal class ObservableCounterImplTest {

    private val descriptor = InstrumentDescriptor(
        name = "requests",
        unit = null,
        description = null,
        kind = InstrumentKind.OBSERVABLE_COUNTER,
        valueType = InstrumentValueType.DOUBLE,
    )
    private val metricDescriptors = listOf(MetricDescriptor.create(descriptor, view = null))
    private lateinit var meter: MeterImpl

    @BeforeTest
    fun setup() {
        meter = createMeter()
    }

    @Test
    fun createObservableCountersExposesIdentity() {
        val longCounter = meter.createObservableLongCounter("obs.long.counter", "1", "desc1")
        kotlin.test.assertEquals("obs.long.counter", longCounter.name)
        kotlin.test.assertEquals("1", longCounter.unit)
        kotlin.test.assertEquals("desc1", longCounter.description)

        val doubleCounter = meter.createObservableDoubleCounter("obs.double.counter", "ms", "desc2")
        kotlin.test.assertEquals("obs.double.counter", doubleCounter.name)
        kotlin.test.assertEquals("ms", doubleCounter.unit)
        kotlin.test.assertEquals("desc2", doubleCounter.description)

        val longUpDown = meter.createObservableLongUpDownCounter("obs.long.updown", "{item}", "desc3")
        kotlin.test.assertEquals("obs.long.updown", longUpDown.name)

        val doubleUpDown = meter.createObservableDoubleUpDownCounter("obs.double.updown", "{item}", "desc4")
        kotlin.test.assertEquals("obs.double.updown", doubleUpDown.name)
    }

    @Test
    fun callbackRunsOncePerCollectAndSharesTimestamp() {
        var invocations = 0
        val counter = meter.createObservableLongCounter(
            "requests.total",
            callbacks = arrayOf({ measurement ->
                invocations++
                measurement.record(10L) { setStringAttribute("route", "/a") }
                measurement.record(20L) { setStringAttribute("route", "/b") }
            }),
        ) as SdkObservableInstrument

        val recorded = mutableListOf<Triple<Long, String?, Long>>()
        val writer = object : ObservableStorageWriter {
            override fun recordLong(value: Long, attributes: AttributesModel, timestampEpochNanos: Long) {
                recorded.add(Triple(value, attributes.attributes["route"] as? String, timestampEpochNanos))
            }

            override fun recordDouble(value: Double, attributes: AttributesModel, timestampEpochNanos: Long) = Unit
        }

        meter.callbackRegistry.collect(mapOf(counter to writer), timestampEpochNanos = 123456L)

        kotlin.test.assertEquals(1, invocations)
        kotlin.test.assertEquals(2, recorded.size)
        kotlin.test.assertEquals(Triple(10L, "/a", 123456L), recorded[0])
        kotlin.test.assertEquals(Triple(20L, "/b", 123456L), recorded[1])
    }

    @Test
    fun recursiveCollectionLeavesTheOuterMeasurementActive() {
        val errors = FakeSdkErrorHandler()
        val registry = CallbackRegistry(errors)
        val counter = ObservableDoubleCounterImpl(descriptor, metricDescriptors, registry)
        val outer = DoubleWriter()
        val nested = DoubleWriter()
        var calls = 0
        counter.registerCallback { measurement ->
            calls++
            if (calls == 1) {
                registry.collect(mapOf(counter to nested), 200L)
                registry.collect(mapOf(counter to nested), 300L)
            }
            measurement.record(1.5)
        }

        registry.collect(mapOf(counter to outer), 100L)

        kotlin.test.assertEquals(1, calls)
        kotlin.test.assertEquals(listOf(1.5 to 100L), outer.records)
        kotlin.test.assertTrue(nested.records.isEmpty())
        kotlin.test.assertEquals(1, errors.apiMisuses.size)
    }

    @Test
    fun failedCallbackClearsMeasurementAndAllowsNextCollection() {
        val errors = FakeSdkErrorHandler()
        val registry = CallbackRegistry(errors)
        val counter = ObservableDoubleCounterImpl(descriptor, metricDescriptors, registry)
        val first = DoubleWriter()
        val second = DoubleWriter()
        val failure = IllegalStateException("callback failed")
        val registration = counter.registerCallback { throw failure }

        registry.collect(mapOf(counter to first), 100L)
        counter.measurement.record(2.5)
        registration.close()
        counter.registerCallback { it.record(3.5) }
        registry.collect(mapOf(counter to second), 200L)

        kotlin.test.assertSame(failure, errors.userCodeErrors.single().cause)
        kotlin.test.assertTrue(first.records.isEmpty())
        kotlin.test.assertEquals(listOf(3.5 to 200L), second.records)
    }

    @Test
    fun callbacksAreScopedToCollectingReader() {
        var readerACallbackRuns = 0
        var readerBCallbackRuns = 0

        val counterA = meter.createObservableDoubleCounter(
            "counter.a",
            callbacks = arrayOf({ m ->
                readerACallbackRuns++
                m.record(1.5)
            }),
        ) as SdkObservableInstrument

        meter.createObservableDoubleCounter(
            "counter.b",
            callbacks = arrayOf({ m ->
                readerBCallbackRuns++
                m.record(2.5)
            }),
        )

        val writerA = DoubleWriter()
        meter.callbackRegistry.collect(mapOf(counterA to writerA), timestampEpochNanos = 999L)

        kotlin.test.assertEquals(1, readerACallbackRuns)
        kotlin.test.assertEquals(0, readerBCallbackRuns)
        kotlin.test.assertEquals(listOf(1.5 to 999L), writerA.records)
    }

    @Test
    fun dropOnlyViewsSuppressInitialAndLaterCallbacks() {
        val drop = View(InstrumentSelector(), aggregation = Aggregation.Drop)
        val dropMeter = createMeter(listOf(drop))
        var calls = 0
        val counter = dropMeter.createObservableLongCounter("requests.total", callbacks = arrayOf({ calls++ }))
        counter.registerCallback { calls++ }
        val instrument = counter as SdkObservableInstrument
        val writer = object : ObservableStorageWriter {
            override fun recordLong(value: Long, attributes: AttributesModel, timestampEpochNanos: Long) = Unit
            override fun recordDouble(value: Double, attributes: AttributesModel, timestampEpochNanos: Long) = Unit
        }

        dropMeter.callbackRegistry.collect(mapOf(instrument to writer), timestampEpochNanos = 1L)

        kotlin.test.assertEquals(0, calls)
    }

    @Test
    fun closingHandleAndInstrumentUnregistersCallbacks() {
        var runs = 0
        val counter = meter.createObservableLongUpDownCounter("queue.items")
        val handle = counter.registerCallback { runs++ }
        val sdkInstrument = counter as SdkObservableInstrument
        val writer = object : ObservableStorageWriter {
            override fun recordLong(value: Long, attributes: AttributesModel, timestampEpochNanos: Long) = Unit
            override fun recordDouble(value: Double, attributes: AttributesModel, timestampEpochNanos: Long) = Unit
        }

        meter.callbackRegistry.collect(mapOf(sdkInstrument to writer), 1L)
        kotlin.test.assertEquals(1, runs)

        handle.close()
        meter.callbackRegistry.collect(mapOf(sdkInstrument to writer), 2L)
        kotlin.test.assertEquals(1, runs)

        counter.registerCallback { runs++ }
        counter.close()
        meter.callbackRegistry.collect(mapOf(sdkInstrument to writer), 3L)
        kotlin.test.assertEquals(1, runs)
    }

    @Test
    fun invalidNamesReturnNoopObservableInstruments() {
        val longCounter = meter.createObservableLongCounter("")
        val doubleCounter = meter.createObservableDoubleCounter("")
        val longUpDown = meter.createObservableLongUpDownCounter("")
        val doubleUpDown = meter.createObservableDoubleUpDownCounter("")

        kotlin.test.assertFalse(longCounter is SdkObservableInstrument)
        kotlin.test.assertFalse(doubleCounter is SdkObservableInstrument)
        kotlin.test.assertFalse(longUpDown is SdkObservableInstrument)
        kotlin.test.assertFalse(doubleUpDown is SdkObservableInstrument)
    }

    @Test
    fun upDownCountersRegisterInitialCallbacks() {
        var longRuns = 0
        var doubleRuns = 0
        val longUpDown = meter.createObservableLongUpDownCounter(
            "updown.long",
            callbacks = arrayOf({ m ->
                longRuns++
                m.record(-5L)
            }),
        ) as SdkObservableInstrument
        val doubleUpDown = meter.createObservableDoubleUpDownCounter(
            "updown.double",
            callbacks = arrayOf({ m ->
                doubleRuns++
                m.record(-2.5)
            }),
        ) as SdkObservableInstrument

        val recordedLongs = mutableListOf<Long>()
        val recordedDoubles = mutableListOf<Double>()
        val writer = object : ObservableStorageWriter {
            override fun recordLong(value: Long, attributes: AttributesModel, timestampEpochNanos: Long) {
                recordedLongs.add(value)
            }

            override fun recordDouble(value: Double, attributes: AttributesModel, timestampEpochNanos: Long) {
                recordedDoubles.add(value)
            }
        }

        meter.callbackRegistry.collect(
            mapOf(longUpDown to writer, doubleUpDown to writer),
            timestampEpochNanos = 500L,
        )

        kotlin.test.assertEquals(1, longRuns)
        kotlin.test.assertEquals(1, doubleRuns)
        kotlin.test.assertEquals(listOf(-5L), recordedLongs)
        kotlin.test.assertEquals(listOf(-2.5), recordedDoubles)
    }

    private fun createMeter(views: List<View> = emptyList()) = MeterProviderImpl(
        MetricsConfig(
            resource = ResourceImpl(AttributesModel(), null),
            sdkErrorHandler = NoopSdkErrorHandler,
            viewRegistry = ViewRegistry(views),
        ),
        AttributeLimitsBehavior(),
    ).getMeter("test") as MeterImpl

    private class DoubleWriter : ObservableStorageWriter {
        val records = mutableListOf<Pair<Double, Long>>()

        override fun recordLong(value: Long, attributes: AttributesModel, timestampEpochNanos: Long) = Unit

        override fun recordDouble(value: Double, attributes: AttributesModel, timestampEpochNanos: Long) {
            records.add(value to timestampEpochNanos)
        }
    }
}
