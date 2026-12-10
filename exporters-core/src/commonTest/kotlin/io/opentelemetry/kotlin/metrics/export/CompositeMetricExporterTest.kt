package io.opentelemetry.kotlin.metrics.export

import io.opentelemetry.kotlin.error.FakeSdkErrorHandler
import io.opentelemetry.kotlin.export.OperationResultCode
import io.opentelemetry.kotlin.metrics.data.AggregationTemporality
import io.opentelemetry.kotlin.metrics.data.FakeMetricData
import io.opentelemetry.kotlin.metrics.instrument.InstrumentKind
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
internal class CompositeMetricExporterTest {

    private val handler = FakeSdkErrorHandler()
    private val events = mutableListOf<String>()
    private val batch = listOf(FakeMetricData())

    private fun fake(
        id: String,
        export: suspend () -> OperationResultCode = { OperationResultCode.Success },
        flush: suspend () -> OperationResultCode = { OperationResultCode.Success },
        shutdown: suspend () -> OperationResultCode = { OperationResultCode.Success },
    ) = FakeMetricExporter(
        id = id,
        events = events,
        exportReturnValue = { export() },
        forceFlushReturnValue = flush,
        shutdownReturnValue = shutdown,
    )

    private fun composite(vararg exporters: MetricExporter) =
        CompositeMetricExporter(exporters.toList(), handler)

    @Test
    fun allDelegatesAreCalledInOrderForEveryOperation() = runTest {
        val exporter = composite(fake("a"), fake("b"))
        assertEquals(OperationResultCode.Success, exporter.export(batch))
        assertEquals(OperationResultCode.Success, exporter.forceFlush())
        assertEquals(OperationResultCode.Success, exporter.shutdown())
        assertEquals(
            listOf("a:export", "b:export", "a:forceFlush", "b:forceFlush", "a:shutdown", "b:shutdown"),
            events,
        )
        assertFalse(handler.hasErrors())
    }

    @Test
    fun aFailingDelegateFailsTheOperationButNotTheOthers() = runTest {
        val failure: suspend () -> OperationResultCode = { OperationResultCode.Failure }
        val exportFails = composite(fake("a", export = failure), fake("b"))
        assertEquals(OperationResultCode.Failure, exportFails.export(batch))
        val flushFails = composite(fake("c"), fake("d", flush = failure))
        assertEquals(OperationResultCode.Failure, flushFails.forceFlush())
        val shutdownFails = composite(fake("e", shutdown = failure), fake("f"))
        assertEquals(OperationResultCode.Failure, shutdownFails.shutdown())
        assertEquals(
            listOf(
                "a:export",
                "b:export",
                "c:forceFlush",
                "d:forceFlush",
                "e:shutdown",
                "f:shutdown",
            ),
            events,
        )
        assertFalse(handler.hasErrors())
    }

    @Test
    fun operationResultsAreIndependentOfEachOther() = runTest {
        val exporter = composite(
            fake(
                "a",
                export = { OperationResultCode.Failure },
                flush = { OperationResultCode.Success },
                shutdown = { OperationResultCode.Failure },
            )
        )
        assertEquals(OperationResultCode.Failure, exporter.export(batch))
        assertEquals(OperationResultCode.Success, exporter.forceFlush())
        assertEquals(OperationResultCode.Failure, exporter.shutdown())
    }

    @Test
    fun aThrowingDelegateIsReportedOnceAndTheOthersStillRun() = runTest {
        val boom: suspend () -> OperationResultCode = { throw IllegalStateException("boom") }
        val exportThrows = composite(fake("a", export = boom), fake("b"))
        assertEquals(OperationResultCode.Failure, exportThrows.export(batch))
        assertEquals(1, handler.userCodeErrors.size)
        val flushThrows = composite(fake("c", flush = boom), fake("d"))
        assertEquals(OperationResultCode.Failure, flushThrows.forceFlush())
        assertEquals(2, handler.userCodeErrors.size)
        val shutdownThrows = composite(fake("e", shutdown = boom), fake("f"))
        assertEquals(OperationResultCode.Failure, shutdownThrows.shutdown())
        assertEquals(3, handler.userCodeErrors.size)
        assertTrue(handler.sdkCodeErrors.isEmpty())
        assertEquals(
            listOf(
                "a:export",
                "b:export",
                "c:forceFlush",
                "d:forceFlush",
                "e:shutdown",
                "f:shutdown",
            ),
            events,
        )
    }

    @Test
    fun exportAfterShutdownFailsWithoutReachingDelegates() = runTest {
        val a = fake("a")
        val b = fake("b")
        val exporter = composite(a, b)
        exporter.shutdown()
        assertEquals(OperationResultCode.Failure, exporter.export(batch))
        assertTrue(a.exportCalls.isEmpty())
        assertTrue(b.exportCalls.isEmpty())
    }

    @Test
    fun hungDelegatesEachGetTheirOwnExportBound() = runTest {
        val hang: suspend () -> OperationResultCode = { awaitCancellation() }
        val exporter = composite(fake("a", export = hang), fake("b", export = hang))
        assertEquals(OperationResultCode.Timeout, exporter.export(batch))
        assertEquals(60_000, testScheduler.currentTime)
        assertEquals(listOf("a:export", "b:export"), events)
        assertFalse(handler.hasErrors())
    }

    @Test
    fun hungDelegatesEachGetTheirOwnFlushAndShutdownBound() = runTest {
        val hang: suspend () -> OperationResultCode = { awaitCancellation() }
        val flush = composite(fake("a", flush = hang), fake("b", flush = hang))
        assertEquals(OperationResultCode.Timeout, flush.forceFlush())
        assertEquals(10_000, testScheduler.currentTime)
        val shutdown = composite(fake("c", shutdown = hang), fake("d", shutdown = hang))
        assertEquals(OperationResultCode.Timeout, shutdown.shutdown())
        assertEquals(20_000, testScheduler.currentTime)
        assertFalse(handler.hasErrors())
    }

    @Test
    fun aTimeoutIsReportedEvenWhenAnotherDelegateFailed() = runTest {
        val exporter = composite(
            fake("a", export = { awaitCancellation() }),
            fake("b", export = { OperationResultCode.Failure }),
        )
        assertEquals(OperationResultCode.Timeout, exporter.export(batch))
        assertEquals(listOf("a:export", "b:export"), events)
    }

    @Test
    fun aTimeoutIsReportedWhateverTheOrderOfResults() = runTest {
        val exporter = composite(
            fake("a", export = { OperationResultCode.Failure }),
            fake("b", export = { awaitCancellation() }),
            fake("c"),
        )
        assertEquals(OperationResultCode.Timeout, exporter.export(batch))
        assertEquals(listOf("a:export", "b:export", "c:export"), events)
    }

    @Test
    fun aTimeoutWinsOverAFailureForFlushAndShutdownToo() = runTest {
        val failure: suspend () -> OperationResultCode = { OperationResultCode.Failure }
        val hang: suspend () -> OperationResultCode = { awaitCancellation() }
        val flush = composite(fake("a", flush = failure), fake("b", flush = hang))
        assertEquals(OperationResultCode.Timeout, flush.forceFlush())
        val shutdown = composite(fake("c", shutdown = failure), fake("d", shutdown = hang))
        assertEquals(OperationResultCode.Timeout, shutdown.shutdown())
    }

    @Test
    fun anExporterPassedMoreThanOnceIsUsedOnce() = runTest {
        val a = fake("a")
        val exporter = composite(a, fake("b"), a)
        exporter.export(batch)
        exporter.shutdown()
        assertEquals(listOf("a:export", "b:export", "a:shutdown", "b:shutdown"), events)
    }

    @Test
    fun aNestedCompositeDoesNotStarveTheExportersAfterIt() = runTest {
        val hang: suspend () -> OperationResultCode = { awaitCancellation() }
        val inner = composite(fake("a", flush = hang), fake("b"))
        val outer = composite(inner, fake("c"))
        assertEquals(OperationResultCode.Timeout, outer.forceFlush())
        assertEquals(listOf("a:forceFlush", "b:forceFlush", "c:forceFlush"), events)
        assertEquals(5_000, testScheduler.currentTime)
    }

    @Test
    fun aNestedCompositeIsNotCutShortByTheOuterBound() = runTest {
        val slow: suspend () -> OperationResultCode = {
            delay(20_000)
            OperationResultCode.Success
        }
        val inner = composite(fake("a", export = slow), fake("b", export = slow))
        val outer = composite(inner, fake("c"))
        assertEquals(OperationResultCode.Success, outer.export(batch))
        assertEquals(listOf("a:export", "b:export", "c:export"), events)
        assertEquals(40_000, testScheduler.currentTime)
    }

    @Test
    fun aCancelledShutdownStillStopsExportsToTheExportersItDidNotReach() = runTest {
        val exporter = composite(fake("a", shutdown = { awaitCancellation() }), fake("b"))
        val job = launch { exporter.shutdown() }
        runCurrent()
        job.cancel()
        runCurrent()
        assertEquals(OperationResultCode.Failure, exporter.export(batch))
        assertEquals(OperationResultCode.Success, exporter.forceFlush())
        assertEquals(listOf("a:shutdown"), events)
        assertEquals(OperationResultCode.Success, exporter.shutdown())
        assertEquals(listOf("a:shutdown", "b:shutdown"), events)
    }

    @Test
    fun anAlreadyGuardedExporterIsNotWrappedAgain() = runTest {
        val a = fake("a")
        val guarded = GuardedMetricExporter(a, handler)
        val outer = composite(guarded, fake("b"))
        assertEquals(OperationResultCode.Success, outer.shutdown())
        assertEquals(OperationResultCode.Success, guarded.shutdown())
        assertEquals(listOf("a:shutdown", "b:shutdown"), events)
    }

    @Test
    fun anOuterCompositeStopsReachingANestedCompositeAfterItsShutdownWasCancelled() = runTest {
        val inner = composite(fake("a", shutdown = { awaitCancellation() }), fake("b"))
        val outer = composite(inner, fake("c"))
        val job = launch { inner.shutdown() }
        runCurrent()
        job.cancel()
        runCurrent()
        assertEquals(OperationResultCode.Failure, outer.export(batch))
        assertEquals(OperationResultCode.Success, outer.forceFlush())
        assertEquals(listOf("a:shutdown", "c:export", "c:forceFlush"), events)
    }

    @Test
    fun singleDelegateTemporalityAndDefaultAggregationArePreserved() {
        val customExporter = object : MetricExporter {
            override suspend fun export(telemetry: List<io.opentelemetry.kotlin.metrics.data.MetricData>) =
                OperationResultCode.Success

            override suspend fun forceFlush() = OperationResultCode.Success

            override suspend fun shutdown() = OperationResultCode.Success

            override fun aggregationTemporality(instrumentKind: InstrumentKind) =
                AggregationTemporality.DELTA

            override fun defaultAggregation(instrumentKind: InstrumentKind) =
                DefaultAggregation.DROP
        }
        val exporter = composite(customExporter)
        assertEquals(AggregationTemporality.DELTA, exporter.aggregationTemporality(InstrumentKind.COUNTER))
        assertEquals(DefaultAggregation.DROP, exporter.defaultAggregation(InstrumentKind.COUNTER))
        assertFalse(handler.hasErrors())
    }

    @Test
    fun matchingDelegateSelectorsReportNoErrors() {
        val exporter = composite(
            selectorExporter(AggregationTemporality.DELTA, DefaultAggregation.DROP),
            selectorExporter(AggregationTemporality.DELTA, DefaultAggregation.DROP),
        )
        assertEquals(AggregationTemporality.DELTA, exporter.aggregationTemporality(InstrumentKind.COUNTER))
        assertEquals(DefaultAggregation.DROP, exporter.defaultAggregation(InstrumentKind.COUNTER))
        assertFalse(handler.hasErrors())
    }

    @Test
    fun conflictingTemporalityAcrossDelegatesReportsApiMisuse() {
        composite(
            selectorExporter(AggregationTemporality.CUMULATIVE, DefaultAggregation.DEFAULT),
            selectorExporter(AggregationTemporality.DELTA, DefaultAggregation.DEFAULT),
        )
        assertTrue(handler.hasErrors())
        assertEquals(InstrumentKind.entries.size, handler.apiMisuses.size)
    }

    @Test
    fun conflictingDefaultAggregationAcrossDelegatesReportsApiMisuse() {
        composite(
            selectorExporter(AggregationTemporality.CUMULATIVE, DefaultAggregation.DEFAULT),
            selectorExporter(AggregationTemporality.CUMULATIVE, DefaultAggregation.DROP),
        )
        assertTrue(handler.hasErrors())
        assertEquals(InstrumentKind.entries.size, handler.apiMisuses.size)
    }

    @Test
    fun throwingErrorHandlerDoesNotAbortConstructionOnSelectorConflict() {
        val throwingHandler = object : io.opentelemetry.kotlin.error.SdkErrorHandler {
            override fun onError(error: io.opentelemetry.kotlin.error.SdkError) {
                error("handler failed")
            }
        }
        val exporter = CompositeMetricExporter(
            listOf(
                selectorExporter(AggregationTemporality.DELTA, DefaultAggregation.DROP),
                selectorExporter(AggregationTemporality.CUMULATIVE, DefaultAggregation.DEFAULT),
            ),
            throwingHandler,
        )
        assertEquals(AggregationTemporality.DELTA, exporter.aggregationTemporality(InstrumentKind.COUNTER))
        assertEquals(DefaultAggregation.DROP, exporter.defaultAggregation(InstrumentKind.COUNTER))
    }

    private fun selectorExporter(
        temporality: AggregationTemporality,
        aggregation: DefaultAggregation,
    ): MetricExporter = object : MetricExporter {
        override suspend fun export(telemetry: List<io.opentelemetry.kotlin.metrics.data.MetricData>) =
            OperationResultCode.Success

        override suspend fun forceFlush() = OperationResultCode.Success

        override suspend fun shutdown() = OperationResultCode.Success

        override fun aggregationTemporality(instrumentKind: InstrumentKind) = temporality

        override fun defaultAggregation(instrumentKind: InstrumentKind) = aggregation
    }
}
