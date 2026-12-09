package io.opentelemetry.kotlin.metrics.export

import io.opentelemetry.kotlin.error.FakeSdkErrorHandler
import io.opentelemetry.kotlin.export.OperationResultCode
import io.opentelemetry.kotlin.metrics.data.AggregationTemporality
import io.opentelemetry.kotlin.metrics.data.FakeMetricData
import io.opentelemetry.kotlin.metrics.instrument.InstrumentKind
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeout
import kotlin.coroutines.cancellation.CancellationException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
internal class GuardedMetricExporterTest {

    private val handler = FakeSdkErrorHandler()
    private val batch = listOf(FakeMetricData(name = "a"), FakeMetricData(name = "b"))

    private fun guarded(delegate: MetricExporter) = GuardedMetricExporter(delegate, handler)

    private fun TestScope.assertTimedOut(result: OperationResultCode, expectedMs: Long) {
        assertEquals(OperationResultCode.Timeout, result)
        assertEquals(expectedMs, testScheduler.currentTime)
        assertFalse(handler.hasErrors())
    }

    private fun assertOneUserCodeError() {
        assertEquals(1, handler.userCodeErrors.size)
        assertTrue(handler.sdkCodeErrors.isEmpty())
    }

    @Test
    fun resultsAndCallsPassThrough() = runTest {
        val delegate = FakeMetricExporter()
        val exporter = guarded(delegate)
        assertEquals(OperationResultCode.Success, exporter.export(batch))
        assertEquals(OperationResultCode.Success, exporter.forceFlush())
        assertEquals(OperationResultCode.Success, exporter.shutdown())
        assertEquals(1, delegate.exportCalls.size)
        assertEquals(1, delegate.forceFlushCalls)
        assertEquals(1, delegate.shutdownCalls)
        assertFalse(handler.hasErrors())
    }

    @Test
    fun delegateFailuresAreReturnedWithoutReportingErrors() = runTest {
        val delegate = FakeMetricExporter(
            exportReturnValue = { OperationResultCode.Failure },
            forceFlushReturnValue = { OperationResultCode.Failure },
            shutdownReturnValue = { OperationResultCode.Failure },
        )
        val exporter = guarded(delegate)
        assertEquals(OperationResultCode.Failure, exporter.export(batch))
        assertEquals(OperationResultCode.Failure, exporter.forceFlush())
        assertEquals(OperationResultCode.Failure, exporter.shutdown())
        assertFalse(handler.hasErrors())
    }

    @Test
    fun delegateThrowingInExportIsReportedAsFailure() = runTest {
        val exporter = guarded(FakeMetricExporter(exportReturnValue = { throw IllegalStateException("boom") }))
        assertEquals(OperationResultCode.Failure, exporter.export(batch))
        assertOneUserCodeError()
    }

    @Test
    fun delegateThrowingInFlushIsReportedAsFailure() = runTest {
        val exporter = guarded(FakeMetricExporter(forceFlushReturnValue = { throw IllegalStateException("boom") }))
        assertEquals(OperationResultCode.Failure, exporter.forceFlush())
        assertOneUserCodeError()
    }

    @Test
    fun delegateThrowingInShutdownIsReportedAsFailure() = runTest {
        val exporter = guarded(FakeMetricExporter(shutdownReturnValue = { throw IllegalStateException("boom") }))
        assertEquals(OperationResultCode.Failure, exporter.shutdown())
        assertOneUserCodeError()
    }

    @Test
    fun delegateThrowingCancellationWhileCallerIsActiveIsReported() = runTest {
        val exporter = guarded(FakeMetricExporter(exportReturnValue = { throw CancellationException("boom") }))
        assertEquals(OperationResultCode.Failure, exporter.export(batch))
        assertOneUserCodeError()
    }

    @Test
    fun cancellingTheCallerPropagatesAndReportsNothing() = runTest {
        val started = CompletableDeferred<Unit>()
        val delegate = FakeMetricExporter(
            exportReturnValue = {
                started.complete(Unit)
                awaitCancellation()
            }
        )
        var returned = false
        val job = launch {
            guarded(delegate).export(batch)
            returned = true
        }
        started.await()
        job.cancel()
        job.join()
        assertTrue(job.isCancelled)
        assertFalse(returned)
        assertFalse(handler.hasErrors())
    }

    @Test
    fun hungExportTimesOutAfterThirtySeconds() = runTest {
        val exporter = guarded(FakeMetricExporter(exportReturnValue = { awaitCancellation() }))
        assertTimedOut(exporter.export(batch), 30_000)
    }

    @Test
    fun theExportBoundCanBeSetToTheCallersOwnTimeout() = runTest {
        val hung = FakeMetricExporter(exportReturnValue = { awaitCancellation() })
        val exporter = GuardedMetricExporter(hung, handler, exportTimeoutMs = 60_000)
        assertTimedOut(exporter.export(batch), 60_000)
        val slow = FakeMetricExporter(
            exportReturnValue = {
                delay(45_000)
                OperationResultCode.Success
            }
        )
        val slowExporter = GuardedMetricExporter(slow, handler, exportTimeoutMs = 60_000)
        assertEquals(OperationResultCode.Success, slowExporter.export(batch))
    }

    @Test
    fun hungFlushTimesOutAfterFiveSeconds() = runTest {
        val exporter = guarded(FakeMetricExporter(forceFlushReturnValue = { awaitCancellation() }))
        assertTimedOut(exporter.forceFlush(), 5_000)
    }

    @Test
    fun hungShutdownTimesOutAfterFiveSeconds() = runTest {
        val exporter = guarded(FakeMetricExporter(shutdownReturnValue = { awaitCancellation() }))
        assertTimedOut(exporter.shutdown(), 5_000)
    }

    @Test
    fun exportAfterAShutdownThatTimedOutStillFailsWithoutCallingTheDelegate() = runTest {
        val delegate = FakeMetricExporter(shutdownReturnValue = { awaitCancellation() })
        val exporter = guarded(delegate)
        assertEquals(OperationResultCode.Timeout, exporter.shutdown())
        assertEquals(OperationResultCode.Failure, exporter.export(batch))
        assertTrue(delegate.exportCalls.isEmpty())
    }

    @Test
    fun errorsThatAreNotExceptionsAreContainedToo() = runTest {
        val exporter = guarded(FakeMetricExporter(exportReturnValue = { throw AssertionError("boom") }))
        assertEquals(OperationResultCode.Failure, exporter.export(batch))
        assertOneUserCodeError()
    }

    @Test
    fun reportedErrorCarriesTheThrownException() = runTest {
        val exporter = guarded(FakeMetricExporter(exportReturnValue = { throw IllegalStateException("boom") }))
        exporter.export(batch)
        val cause = handler.userCodeErrors.single().cause
        assertTrue(cause is IllegalStateException)
        assertEquals("boom", cause.message)
    }

    @Test
    fun failureAfterSuspendingIsContainedToo() = runTest {
        val late: suspend () -> Nothing = {
            delay(10)
            error("late")
        }
        val exporter = guarded(
            FakeMetricExporter(
                exportReturnValue = { late() },
                forceFlushReturnValue = { late() },
                shutdownReturnValue = { late() },
            )
        )
        assertEquals(OperationResultCode.Failure, exporter.export(batch))
        assertEquals(OperationResultCode.Failure, exporter.forceFlush())
        assertEquals(OperationResultCode.Failure, exporter.shutdown())
        assertEquals(3, handler.userCodeErrors.size)
        assertTrue(handler.sdkCodeErrors.isEmpty())
    }

    @Test
    fun exportArrivingWhileShutdownIsRunningFailsWithoutCallingTheDelegate() = runTest {
        val delegate = FakeMetricExporter(
            shutdownReturnValue = {
                delay(100)
                OperationResultCode.Success
            }
        )
        val exporter = guarded(delegate)
        val shutdown = async { exporter.shutdown() }
        delay(10)
        assertEquals(OperationResultCode.Failure, exporter.export(batch))
        assertTrue(delegate.exportCalls.isEmpty())
        assertEquals(OperationResultCode.Success, shutdown.await())
    }

    @Test
    fun slowButFinishingExportSucceeds() = runTest {
        val exporter = guarded(
            FakeMetricExporter(
                exportReturnValue = {
                    delay(20_000)
                    OperationResultCode.Success
                }
            )
        )
        assertEquals(OperationResultCode.Success, exporter.export(batch))
        assertEquals(20_000, testScheduler.currentTime)
    }

    @Test
    fun exportAfterShutdownFailsWithoutCallingTheDelegate() = runTest {
        val delegate = FakeMetricExporter()
        val exporter = guarded(delegate)
        exporter.shutdown()
        assertEquals(OperationResultCode.Failure, exporter.export(batch))
        assertTrue(delegate.exportCalls.isEmpty())
        assertFalse(handler.hasErrors())
    }

    @Test
    fun secondShutdownSucceedsWithoutShuttingTheDelegateDownAgain() = runTest {
        val delegate = FakeMetricExporter(shutdownReturnValue = { OperationResultCode.Failure })
        val exporter = guarded(delegate)
        assertEquals(OperationResultCode.Failure, exporter.shutdown())
        assertEquals(OperationResultCode.Success, exporter.shutdown())
        assertEquals(1, delegate.shutdownCalls)
    }

    @Test
    fun concurrentShutdownsShutTheDelegateDownOnce() = runTest {
        val delegate = FakeMetricExporter(
            shutdownReturnValue = {
                delay(100)
                OperationResultCode.Success
            }
        )
        val exporter = guarded(delegate)
        val results = listOf(async { exporter.shutdown() }, async { exporter.shutdown() }).awaitAll()
        assertEquals(listOf(OperationResultCode.Success, OperationResultCode.Success), results)
        assertEquals(1, delegate.shutdownCalls)
    }

    @Test
    fun flushAfterShutdownSucceedsWithoutCallingTheDelegate() = runTest {
        val delegate = FakeMetricExporter(forceFlushReturnValue = { OperationResultCode.Failure })
        val exporter = guarded(delegate)
        exporter.shutdown()
        assertEquals(OperationResultCode.Success, exporter.forceFlush())
        assertEquals(0, delegate.forceFlushCalls)
    }

    @Test
    fun aCallersOwnTimeoutEndsTheCallAtItsDeadline() = runTest {
        val exporter = guarded(FakeMetricExporter(exportReturnValue = { awaitCancellation() }))
        assertFailsWith<TimeoutCancellationException> { withTimeout(10_000) { exporter.export(batch) } }
        assertEquals(10_000, testScheduler.currentTime)
        assertFalse(handler.hasErrors())
    }

    @Test
    fun temporalityAndDefaultAggregationPassThrough() {
        val delegate = object : MetricExporter {
            override suspend fun export(telemetry: List<io.opentelemetry.kotlin.metrics.data.MetricData>) =
                OperationResultCode.Success

            override suspend fun forceFlush() = OperationResultCode.Success

            override suspend fun shutdown() = OperationResultCode.Success

            override fun aggregationTemporality(instrumentKind: InstrumentKind) =
                AggregationTemporality.DELTA

            override fun defaultAggregation(instrumentKind: InstrumentKind) =
                DefaultAggregation.DROP
        }
        val exporter = guarded(delegate)
        assertEquals(AggregationTemporality.DELTA, exporter.aggregationTemporality(InstrumentKind.COUNTER))
        assertEquals(DefaultAggregation.DROP, exporter.defaultAggregation(InstrumentKind.COUNTER))
        assertFalse(handler.hasErrors())
    }

    @Test
    fun throwingInTemporalityAndDefaultAggregationReportsErrorAndReturnsFallback() {
        val delegate = object : MetricExporter {
            override suspend fun export(telemetry: List<io.opentelemetry.kotlin.metrics.data.MetricData>) =
                OperationResultCode.Success

            override suspend fun forceFlush() = OperationResultCode.Success

            override suspend fun shutdown() = OperationResultCode.Success

            override fun aggregationTemporality(instrumentKind: InstrumentKind): AggregationTemporality {
                throw IllegalStateException("boom")
            }

            override fun defaultAggregation(instrumentKind: InstrumentKind): DefaultAggregation {
                throw IllegalStateException("boom")
            }
        }
        val exporter = guarded(delegate)
        assertEquals(AggregationTemporality.CUMULATIVE, exporter.aggregationTemporality(InstrumentKind.COUNTER))
        assertEquals(1, handler.userCodeErrors.size)
        assertEquals(DefaultAggregation.DEFAULT, exporter.defaultAggregation(InstrumentKind.COUNTER))
        assertEquals(2, handler.userCodeErrors.size)
        assertTrue(handler.sdkCodeErrors.isEmpty())
    }
}
