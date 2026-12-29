package io.opentelemetry.kotlin

import io.opentelemetry.kotlin.clock.FakeClock
import io.opentelemetry.kotlin.error.FakeSdkErrorHandler
import io.opentelemetry.kotlin.export.OperationResultCode
import io.opentelemetry.kotlin.framework.SdkTracker
import io.opentelemetry.kotlin.metrics.export.FakeMetricReader
import io.opentelemetry.kotlin.metrics.export.MetricCollectionRegistration
import io.opentelemetry.kotlin.metrics.export.MetricReader
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.test.runTest
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNotSame
import kotlin.test.assertSame
import kotlin.test.assertTrue

@OptIn(ExperimentalApi::class)
internal class CreateOpenTelemetryMetricReaderTest {
    private val sdks = SdkTracker()

    @AfterTest
    fun tearDown() = sdks.shutdownAll()

    private fun createSdk(vararg readers: MetricReader, errors: FakeSdkErrorHandler = FakeSdkErrorHandler()) =
        createOpenTelemetry {
            errorHandler(errors)
            meterProvider {
                readers.forEach { reader -> metricReader { reader } }
            }
        }.also(sdks::track)

    @Test
    fun readersReceiveSeparateRegistrations() = runTest {
        val first = FakeMetricReader()
        val second = FakeMetricReader()
        createSdk(first, second)

        val firstRegistration = assertNotNull(first.registration)
        val secondRegistration = assertNotNull(second.registration)
        assertNotSame(firstRegistration, secondRegistration)
        assertTrue(firstRegistration.collectAllMetrics().isEmpty())
        assertTrue(secondRegistration.collectAllMetrics().isEmpty())
    }

    @Test
    fun forceFlushAndShutdownReachEachRegisteredReaderOnce() = runTest {
        val first = FakeMetricReader()
        val second = FakeMetricReader()
        val sdk = createSdk(first, second)

        sdk.forceFlush()
        sdk.shutdown()
        sdk.shutdown()

        for (reader in listOf(first, second)) {
            assertEquals(1, reader.forceFlushCalls)
            assertEquals(1, reader.shutdownCalls)
        }
    }

    @Test
    fun slowReaderDoesNotDelayOtherReadersUntilTimeout() = runTest {
        val slow = object : MetricReader by FakeMetricReader() {
            override suspend fun forceFlush(): OperationResultCode = awaitCancellation()
            override suspend fun shutdown(): OperationResultCode = awaitCancellation()
        }
        val fast = FakeMetricReader()
        val sdk = createSdk(slow, fast)

        val flush = async { sdk.forceFlush() }
        testScheduler.runCurrent()
        assertEquals(1, fast.forceFlushCalls)
        assertEquals(OperationResultCode.Timeout, flush.await())

        val shutdown = async { sdk.shutdown() }
        testScheduler.runCurrent()
        assertEquals(1, fast.shutdownCalls)
        assertEquals(OperationResultCode.Timeout, shutdown.await())
    }

    @Test
    fun readerFactoriesRunOnceInOrderWithTheConfiguredClock() {
        val calls = mutableListOf<String>()
        createOpenTelemetry {
            meterProvider {
                metricReader {
                    calls.add("first at ${clock.now()}")
                    FakeMetricReader()
                }
                metricReader {
                    calls.add("second at ${clock.now()}")
                    FakeMetricReader()
                }
            }
            clock(FakeClock(time = 42))
        }.also(sdks::track)

        assertEquals(listOf("first at 42", "second at 42"), calls)
    }

    @Test
    fun duplicateRegistrationIsReportedOnce() = runTest {
        val errors = FakeSdkErrorHandler()
        val reader = FakeMetricReader()
        val sdk = createOpenTelemetry {
            errorHandler(errors)
            meterProvider { metricReader { reader } }
            meterProvider { metricReader { reader } }
        }.also(sdks::track)

        assertEquals("MeterProviderConfigDsl.metricReader", errors.apiMisuses.single().api)
        sdk.shutdown()
        assertEquals(1, reader.shutdownCalls)
    }

    @Test
    fun secondProviderCannotTakeOverReader() = runTest {
        val reader = FakeMetricReader()
        val first = createSdk(reader)
        val original = assertNotNull(reader.registration)
        val errors = FakeSdkErrorHandler()
        val second = createSdk(reader, errors = errors)

        assertSame(original, reader.registration)
        assertTrue(errors.apiMisuses.any { it.api == "MeterProviderConfigDsl.metricReader" })
        second.forceFlush()
        second.shutdown()
        assertEquals(0, reader.forceFlushCalls)
        assertEquals(0, reader.shutdownCalls)
        first.shutdown()
        assertEquals(1, reader.shutdownCalls)
    }

    @Test
    fun factoryFailureDoesNotPreventOtherReadersFromRegistering() {
        val errors = FakeSdkErrorHandler()
        val healthy = FakeMetricReader()
        createOpenTelemetry {
            meterProvider {
                metricReader { error("boom") }
                metricReader { healthy }
            }
            errorHandler(errors)
        }.also(sdks::track)

        assertEquals("boom", errors.userCodeErrors.single().cause.message)
        assertNotNull(healthy.registration)
    }

    @Test
    fun registrationFailureDoesNotPreventOtherReadersFromRegistering() = runTest {
        val errors = FakeSdkErrorHandler()
        val rejected = FakeMetricReader()
        val broken = object : MetricReader by rejected {
            override fun register(registration: MetricCollectionRegistration): Boolean = error("boom")
        }
        val healthy = FakeMetricReader()
        val sdk = createSdk(broken, healthy, errors = errors)

        assertEquals("boom", errors.userCodeErrors.single().cause.message)
        assertNotNull(healthy.registration)
        sdk.forceFlush()
        sdk.shutdown()
        assertEquals(0, rejected.forceFlushCalls)
        assertEquals(0, rejected.shutdownCalls)
        assertEquals(1, healthy.forceFlushCalls)
        assertEquals(1, healthy.shutdownCalls)
    }

    @Test
    fun disabledSdkDoesNotCreateReaders() {
        var created = false
        createOpenTelemetry {
            meterProvider {
                metricReader {
                    created = true
                    FakeMetricReader()
                }
            }
            disabled(true)
        }.also(sdks::track)

        assertFalse(created)
    }
}
