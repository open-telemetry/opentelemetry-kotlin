package io.opentelemetry.kotlin.metrics

import io.opentelemetry.kotlin.InstrumentationScopeInfo
import io.opentelemetry.kotlin.clock.FakeClock
import io.opentelemetry.kotlin.createOpenTelemetry
import io.opentelemetry.kotlin.error.FakeSdkErrorHandler
import io.opentelemetry.kotlin.export.OperationResultCode
import io.opentelemetry.kotlin.framework.SdkTracker
import io.opentelemetry.kotlin.metrics.data.AggregationTemporality
import io.opentelemetry.kotlin.metrics.data.AggregationTemporality.CUMULATIVE
import io.opentelemetry.kotlin.metrics.data.AggregationTemporality.DELTA
import io.opentelemetry.kotlin.metrics.data.LongPointImpl
import io.opentelemetry.kotlin.metrics.data.LongSumDataImpl
import io.opentelemetry.kotlin.metrics.data.MetricData
import io.opentelemetry.kotlin.metrics.data.MetricDataImpl
import io.opentelemetry.kotlin.metrics.export.FakeMetricReader
import io.opentelemetry.kotlin.metrics.export.MetricReader
import io.opentelemetry.kotlin.metrics.instrument.InstrumentDescriptor
import io.opentelemetry.kotlin.metrics.instrument.InstrumentKind
import io.opentelemetry.kotlin.metrics.instrument.InstrumentValueType
import io.opentelemetry.kotlin.resource.Resource
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.test.runTest
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertSame
import kotlin.test.assertTrue

internal abstract class MetricReaderPipelineTestBase {
    protected val reader = FakeMetricReader()
    private val sdks = SdkTracker()
    protected val errors = FakeSdkErrorHandler()
    protected val testClock = FakeClock(time = 10)

    @AfterTest
    fun tearDown() = sdks.shutdownAll()

    protected fun createSdk(first: MetricReader, vararg others: MetricReader) = createOpenTelemetry {
        val config = this
        errorHandler(errors)
        meterProvider {
            metricReader {
                // Storage must see the final clock even when a reader factory replaces it.
                config.clock(testClock)
                first
            }
            others.forEach { other -> metricReader { other } }
        }
    }.also(sdks::track)
}

internal class MetricReaderPipelineTest : MetricReaderPipelineTestBase() {
    @Test
    fun eachReaderCollectsOnItsOwnSchedule() = runTest {
        val fast = FakeMetricReader()
        val slow = FakeMetricReader()
        val cumulative = FakeMetricReader()
        val sdk = createSdk(fast.withDelta(), slow.withDelta(), cumulative)
        val meter = sdk.meterProvider.getMeter("checkout") as MeterImpl
        val storages = meter.testStorages()

        storages.forEach { it.add(3) }
        testClock.time = 20
        fast.assertSum(DELTA, 3, 10, 20)
        cumulative.assertSum(CUMULATIVE, 3, 10, 20)

        storages.forEach { it.add(2) }
        testClock.time = 30
        fast.assertSum(DELTA, 2, 20, 30)
        slow.assertSum(DELTA, 5, 10, 30)
        cumulative.assertSum(CUMULATIVE, 5, 10, 30)

        testClock.time = 40
        assertTrue(fast.collect().isEmpty())
        cumulative.assertSum(CUMULATIVE, 5, 10, 40)
        storages.forEach { it.add(1) }
        testClock.time = 50
        fast.assertSum(DELTA, 1, 40, 50)
        assertTrue(errors.errors.isEmpty())
    }

    @Test
    fun streamsAreScopedToTheirMeterAndShareACollectionTimestamp() = runTest {
        val provider = createSdk(reader).meterProvider
        val first = provider.getMeter("first") as MeterImpl
        val second = provider.getMeter("second") as MeterImpl
        val storage = first.testStorages().single()
        assertSame(storage, first.testStorages().single())
        storage.add(1)
        storage.beforeCollect = { testClock.time++ }
        second.testStorages().single().add(2)

        testClock.time = 20
        val metrics = reader.collect()
        assertEquals(2, metrics.size)
        assertEquals(
            mapOf(first.instrumentationScopeInfo to 1L, second.instrumentationScopeInfo to 2L),
            metrics.associate { it.instrumentationScopeInfo to (it.data as LongSumDataImpl).points.single().value },
        )
        for (metric in metrics) {
            assertSame(first.resource, metric.resource)
            assertEquals(20L, metric.data.points.single().epochNanos)
        }
    }

    @Test
    fun registrationDuringCollectionTakesEffectOnNextSnapshot() = runTest {
        val meter = createSdk(reader).meterProvider.getMeter("checkout") as MeterImpl
        val first = meter.testStorages("first").single()
        first.add(1)
        first.beforeCollect = { meter.testStorages("second").single().add(2) }

        assertEquals("first", reader.collect().single().name)
        assertEquals(setOf("first", "second"), reader.collect().map { it.name }.toSet())
    }

    @Test
    fun skipsDisabledEmptyAndFailedStreamsWithoutLosingHealthyOnes() = runTest {
        val meter = createSdk(reader).meterProvider.getMeter("checkout") as MeterImpl
        meter.testStorages("disabled").single().apply {
            isEnabled = false
            beforeCollect = { error("disabled") }
        }
        meter.testStorages("empty")
        meter.testStorages("broken").single().beforeCollect = { error("broken") }
        meter.testStorages("healthy").single().add(1)

        assertEquals("healthy", reader.collect().single().name)
        assertEquals("broken", errors.sdkCodeErrors.single().cause.message)
    }

    @Test
    fun failingTemporalitySelectorFallsBackToCumulative() = runTest {
        val broken = object : MetricReader by reader {
            override fun aggregationTemporality(instrumentKind: InstrumentKind) = error("selector")
        }
        val meter = createSdk(broken).meterProvider.getMeter("checkout") as MeterImpl
        meter.testStorages().single().add(1)

        testClock.time = 20
        reader.assertSum(CUMULATIVE, 1, 10, 20)
        assertEquals("selector", errors.userCodeErrors.single().cause.message)
    }

    @Test
    fun shutdownReleasesEachReaderAfterItsFinalCollection() = runTest {
        val slow = object : MetricReader by FakeMetricReader() {
            override suspend fun shutdown(): OperationResultCode = awaitCancellation()
        }
        var finalMetrics = emptyList<MetricData>()
        val fast = object : MetricReader by reader {
            override suspend fun shutdown(): OperationResultCode {
                finalMetrics = reader.collect()
                return OperationResultCode.Success
            }
        }
        val sdk = createSdk(slow, fast)
        val meter = sdk.meterProvider.getMeter("checkout") as MeterImpl
        meter.testStorages().forEach { it.add(1) }

        val shutdown = async { sdk.shutdown() }
        testScheduler.runCurrent()
        assertTrue(shutdown.isActive)
        assertEquals("active", finalMetrics.single().name)
        assertTrue(reader.collect().isEmpty())
        assertEquals(OperationResultCode.Timeout, shutdown.await())
        assertTrue(meter.testStorages().isEmpty())
    }

    private fun FakeMetricReader.withDelta() = object : MetricReader by this {
        override fun aggregationTemporality(instrumentKind: InstrumentKind): AggregationTemporality {
            check(instrumentKind == InstrumentKind.UP_DOWN_COUNTER)
            return DELTA
        }
    }

    private suspend fun FakeMetricReader.collect() = checkNotNull(registration).collectAllMetrics()

    private suspend fun FakeMetricReader.assertSum(temporality: AggregationTemporality, value: Long, start: Long, end: Long) {
        val point = LongPointImpl(value, emptyMap(), start, end)
        assertEquals(LongSumDataImpl(listOf(point), false, temporality), collect().single().data)
    }
}

internal fun MeterImpl.testStorages(name: String = "active"): List<TestMetricStorage> {
    val instrument = InstrumentDescriptor(name, null, null, InstrumentKind.UP_DOWN_COUNTER, InstrumentValueType.LONG)
    val descriptor = MetricDescriptor.create(instrument, null)
    return registerStorages(descriptor) { temporality, start ->
        TestMetricStorage(descriptor, temporality, start)
    }.map { it as TestMetricStorage }
}

internal class TestMetricStorage(
    override val descriptor: MetricDescriptor,
    private val temporality: AggregationTemporality,
    private var start: Long,
) : MetricStorage {
    override var isEnabled = true
    var beforeCollect: () -> Unit = {}
    private var value: Long? = null

    fun add(delta: Long) {
        value = (value ?: 0L) + delta
    }

    override fun collect(resource: Resource, instrumentationScopeInfo: InstrumentationScopeInfo, timestampEpochNanos: Long): MetricData {
        beforeCollect()
        val points = value?.let { listOf(LongPointImpl(it, emptyMap(), start, timestampEpochNanos)) }.orEmpty()
        if (temporality == DELTA) {
            value = null
            start = timestampEpochNanos
        }
        val sum = LongSumDataImpl(points, false, temporality)
        return with(descriptor) { MetricDataImpl(resource, instrumentationScopeInfo, name, description, unit, sum) }
    }
}
