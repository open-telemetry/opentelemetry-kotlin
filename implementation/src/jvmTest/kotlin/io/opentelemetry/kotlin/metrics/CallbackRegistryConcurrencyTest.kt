package io.opentelemetry.kotlin.metrics

import io.opentelemetry.kotlin.attributes.AttributesModel
import io.opentelemetry.kotlin.error.NoopSdkErrorHandler
import io.opentelemetry.kotlin.metrics.instrument.InstrumentDescriptor
import io.opentelemetry.kotlin.metrics.instrument.InstrumentKind
import io.opentelemetry.kotlin.metrics.instrument.InstrumentValueType
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

internal class CallbackRegistryConcurrencyTest {
    private val descriptor = InstrumentDescriptor(
        name = "requests",
        unit = null,
        description = null,
        kind = InstrumentKind.OBSERVABLE_COUNTER,
        valueType = InstrumentValueType.LONG,
    )
    private val metricDescriptors = listOf(MetricDescriptor.create(descriptor, view = null))
    private val registry = CallbackRegistry(NoopSdkErrorHandler)
    private val counter = ObservableLongCounterImpl(descriptor, metricDescriptors, registry)

    @Test
    fun concurrentReadersEachReceiveEveryObservationOnce() {
        val readerA = RecordingWriter()
        val readerB = RecordingWriter()
        val firstRecord = CountDownLatch(1)
        val secondStarted = CountDownLatch(1)
        val secondFinished = CountDownLatch(1)
        val calls = AtomicInteger()
        var callsBeforeFirstReturned = 0
        counter.registerCallback { measurement ->
            val call = calls.incrementAndGet()
            measurement.record(10L * call) { setStringAttribute("route", "/a") }
            if (call == 1) {
                firstRecord.countDown()
                check(secondStarted.await(TIMEOUT_SECONDS, TimeUnit.SECONDS))
                // Give an overlapping collection time to clear the first reader's writer.
                secondFinished.await(OVERLAP_WINDOW_MS, TimeUnit.MILLISECONDS)
                callsBeforeFirstReturned = calls.get()
            }
            measurement.record(20L * call) { setStringAttribute("route", "/b") }
        }

        val worker = Executors.newSingleThreadExecutor()
        try {
            val second = worker.submit {
                check(firstRecord.await(TIMEOUT_SECONDS, TimeUnit.SECONDS))
                secondStarted.countDown()
                registry.collect(mapOf(counter to readerB), 200L)
                secondFinished.countDown()
            }
            registry.collect(mapOf(counter to readerA), 100L)
            second.get(TIMEOUT_SECONDS, TimeUnit.SECONDS)
        } finally {
            worker.shutdownNow()
        }

        assertEquals(listOf(10L to 100L, 20L to 100L), readerA.records)
        assertEquals(listOf(20L to 200L, 40L to 200L), readerB.records)
        assertEquals(1, callsBeforeFirstReturned)
        assertEquals(2, calls.get())
    }

    @Test
    fun callbackDoesNotBlockRegistrationOrCloseOnAnotherThread() {
        val worker = Executors.newSingleThreadExecutor()
        var completed = false
        counter.registerCallback {
            worker.submit {
                counter.registerCallback { }.close()
                counter.close()
            }.get(TIMEOUT_SECONDS, TimeUnit.SECONDS)
            completed = true
        }
        try {
            registry.collect(mapOf(counter to RecordingWriter()), 100L)
        } finally {
            worker.shutdownNow()
        }
        assertTrue(completed)
    }

    private class RecordingWriter : ObservableStorageWriter {
        val records = mutableListOf<Pair<Long, Long>>()

        override fun recordLong(value: Long, attributes: AttributesModel, timestampEpochNanos: Long) {
            records.add(value to timestampEpochNanos)
        }

        override fun recordDouble(value: Double, attributes: AttributesModel, timestampEpochNanos: Long) = Unit
    }

    private companion object {
        const val TIMEOUT_SECONDS = 5L
        const val OVERLAP_WINDOW_MS = 250L
    }
}
