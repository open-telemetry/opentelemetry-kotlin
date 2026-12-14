package io.opentelemetry.kotlin.metrics

import io.opentelemetry.kotlin.ExperimentalApi
import io.opentelemetry.kotlin.attributes.AttributesModel
import io.opentelemetry.kotlin.behavior.AttributeLimitsBehavior
import io.opentelemetry.kotlin.error.NoopSdkErrorHandler
import io.opentelemetry.kotlin.init.config.MetricsConfig
import io.opentelemetry.kotlin.resource.ResourceImpl
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(ExperimentalApi::class)
internal class ObservableCounterImplTest {

    private lateinit var meter: MeterImpl

    @BeforeTest
    fun setup() {
        meter = MeterProviderImpl(
            MetricsConfig(
                resource = ResourceImpl(AttributesModel(), null),
                sdkErrorHandler = NoopSdkErrorHandler,
            ),
            AttributeLimitsBehavior(),
        ).getMeter("test") as MeterImpl
    }

    @Test
    fun createObservableCountersExposesIdentity() {
        val longCounter = meter.createObservableLongCounter("obs.long.counter", "1", "desc1")
        assertEquals("obs.long.counter", longCounter.name)
        assertEquals("1", longCounter.unit)
        assertEquals("desc1", longCounter.description)

        val doubleCounter = meter.createObservableDoubleCounter("obs.double.counter", "ms", "desc2")
        assertEquals("obs.double.counter", doubleCounter.name)
        assertEquals("ms", doubleCounter.unit)
        assertEquals("desc2", doubleCounter.description)

        val longUpDown = meter.createObservableLongUpDownCounter("obs.long.updown", "{item}", "desc3")
        assertEquals("obs.long.updown", longUpDown.name)

        val doubleUpDown = meter.createObservableDoubleUpDownCounter("obs.double.updown", "{item}", "desc4")
        assertEquals("obs.double.updown", doubleUpDown.name)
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

        assertEquals(1, invocations)
        assertEquals(2, recorded.size)
        assertEquals(Triple(10L, "/a", 123456L), recorded[0])
        assertEquals(Triple(20L, "/b", 123456L), recorded[1])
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

        val recordedA = mutableListOf<Double>()
        val writerA = object : ObservableStorageWriter {
            override fun recordLong(value: Long, attributes: AttributesModel, timestampEpochNanos: Long) = Unit
            override fun recordDouble(value: Double, attributes: AttributesModel, timestampEpochNanos: Long) {
                recordedA.add(value)
            }
        }

        meter.callbackRegistry.collect(mapOf(counterA to writerA), timestampEpochNanos = 999L)

        assertEquals(1, readerACallbackRuns)
        assertEquals(0, readerBCallbackRuns)
        assertEquals(listOf(1.5), recordedA)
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
        assertEquals(1, runs)

        handle.close()
        meter.callbackRegistry.collect(mapOf(sdkInstrument to writer), 2L)
        assertEquals(1, runs)

        counter.registerCallback { runs++ }
        counter.close()
        meter.callbackRegistry.collect(mapOf(sdkInstrument to writer), 3L)
        assertEquals(1, runs)
    }
}
