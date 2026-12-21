package io.opentelemetry.kotlin.metrics

import io.opentelemetry.kotlin.Clock
import io.opentelemetry.kotlin.metrics.export.FakeMetricReader
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.runBlocking
import java.util.concurrent.CountDownLatch
import java.util.concurrent.CyclicBarrier
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertSame
import kotlin.test.assertTrue

internal class MetricReaderPipelineConcurrencyTest : MetricReaderPipelineTestBase() {
    private val other = FakeMetricReader()
    private val sdk = createSdk(reader, other)
    private val registration = checkNotNull(reader.registration)
    private val meter = sdk.meterProvider.getMeter("checkout") as MeterImpl
    private val storages = meter.testStorages().onEach { it.add(1) }
    private val worker = Executors.newSingleThreadExecutor().asCoroutineDispatcher()

    @AfterTest
    fun closeWorker() = worker.close()

    @Test
    fun concurrentRegistrationCreatesOneStorage() = runBlocking {
        // Hold both callers between the initial lookup and the write lock.
        val barrier = CyclicBarrier(2)
        val clock = Clock { barrier.await(5, TimeUnit.SECONDS).toLong() }
        val pipeline = MetricReaderPipeline(FakeMetricReader(), meter.resource, clock, errors)
        val descriptor = storages.first().descriptor
        val calls = AtomicInteger()
        fun register() = pipeline.getOrCreateStorage(meter.instrumentationScopeInfo, descriptor) { temporality, start ->
            calls.incrementAndGet()
            TestMetricStorage(descriptor, temporality, start)
        }
        val first = async(worker) { register() }
        assertSame(checkNotNull(register()), first.await())
        assertEquals(1, calls.get())
        assertTrue(errors.errors.isEmpty())
    }

    @Test
    fun recursiveCollectionIsIgnoredAndReportedOnce() = runBlocking {
        storages.first().beforeCollect = {
            runBlocking { check(registration.collectAllMetrics().isEmpty()) }
        }
        repeat(2) { assertEquals(1, registration.collectAllMetrics().size) }
        assertEquals("MetricCollectionRegistration.collectAllMetrics", errors.apiMisuses.single().api)
    }

    @Test
    fun queuedCollectionCanBeCancelledWhileAnotherCollectionIsRunning() = runBlocking {
        val entered = CountDownLatch(1)
        val release = CountDownLatch(1)
        val calls = AtomicInteger()
        storages.first().beforeCollect = {
            if (calls.incrementAndGet() == 1) {
                entered.countDown()
                check(release.await(5, TimeUnit.SECONDS))
            }
        }
        try {
            val first = async(worker) { registration.collectAllMetrics() }
            assertTrue(entered.await(5, TimeUnit.SECONDS))
            assertEquals(1, checkNotNull(other.registration).collectAllMetrics().size)

            // Start inline so the request has reached the gate before cancellation.
            val queued = async(start = CoroutineStart.UNDISPATCHED) { registration.collectAllMetrics() }
            assertTrue(queued.isActive)
            queued.cancelAndJoin()
            assertTrue(queued.isCancelled)
            assertTrue(first.isActive)

            val next = async(start = CoroutineStart.UNDISPATCHED) { registration.collectAllMetrics() }
            assertTrue(next.isActive)
            assertEquals(1, calls.get())
            release.countDown()
            assertEquals(1, first.await().size)
            assertEquals(1, next.await().size)
            assertEquals(2, calls.get())
            assertTrue(errors.errors.isEmpty())
        } finally {
            release.countDown()
        }
    }
}
