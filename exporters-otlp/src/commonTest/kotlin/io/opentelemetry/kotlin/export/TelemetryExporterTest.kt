package io.opentelemetry.kotlin.export

import io.opentelemetry.kotlin.ExperimentalApi
import io.opentelemetry.kotlin.error.FakeSdkErrorHandler
import io.opentelemetry.kotlin.error.NoopSdkErrorHandler
import io.opentelemetry.kotlin.error.SdkErrorHandler
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalApi::class, ExperimentalCoroutinesApi::class)
internal class TelemetryExporterTest {

    private fun TestScope.initTelemetryExporter(
        initialDelayMs: Long = 100,
        maxAttemptIntervalMs: Long = 1000,
        maxAttempts: Int = 3,
        random: Random = Random.Default,
        sdkErrorHandler: SdkErrorHandler = NoopSdkErrorHandler,
        // Most tests cover retries, flushing and shutdown, so by default an export has no deadline.
        exportTimeoutMs: Long = 0,
        exportAction: suspend (List<String>) -> OtlpResponse = { OtlpResponse.Success },
    ) = TelemetryExporter(
        initialDelayMs = initialDelayMs,
        maxAttemptIntervalMs = maxAttemptIntervalMs,
        maxAttempts = maxAttempts,
        sdkErrorHandler = sdkErrorHandler,
        coroutineContext = StandardTestDispatcher(testScheduler),
        timeSource = testScheduler.timeSource,
        random = random,
        exportTimeoutMs = exportTimeoutMs,
        exportAction = exportAction,
    )

    @Test
    fun testExportReturnsFailureAfterShutdown() = runTest {
        initTelemetryExporter().withShutdown { exporter ->
            assertEquals(OperationResultCode.Success, exporter.shutdown())
            assertEquals(OperationResultCode.Failure, exporter.export(listOf("data")))
        }
    }

    @Test
    fun testShutdownReturnsSuccessOnSecondCall() = runTest {
        initTelemetryExporter().withShutdown { exporter ->
            assertEquals(OperationResultCode.Success, exporter.shutdown())
            assertEquals(OperationResultCode.Success, exporter.shutdown())
        }
    }

    @Test
    fun testForceFlushWorksAfterShutdown() = runTest {
        initTelemetryExporter().withShutdown { exporter ->
            assertEquals(OperationResultCode.Success, exporter.shutdown())
            assertEquals(OperationResultCode.Success, exporter.forceFlush())
        }
    }

    @Test
    fun testExportSucceedsBeforeShutdown() = runTest {
        initTelemetryExporter().withShutdown { exporter ->
            assertEquals(OperationResultCode.Success, exporter.export(listOf("data")))
        }
    }

    @Test
    fun testClientErrorIsNotRetried() = runTest {
        var attempts = 0
        val exporter = initTelemetryExporter {
            attempts++
            OtlpResponse.ClientError(400, null)
        }
        exporter.withShutdown {
            assertEquals(OperationResultCode.Failure, exporter.export(listOf("data")))
            advanceTimeBy(5_000)
            assertEquals(1, attempts)
        }
    }

    @Test
    fun testTerminalResponsesAreNotRetried() = runTest {
        listOf(
            OtlpResponse.ServerError(500, null),
            OtlpResponse.UnexpectedStatus(301),
            OtlpResponse.ResponseTooLarge(503),
            OtlpResponse.PartialSuccess(1, null),
            OtlpResponse.EncodingFailed,
            OtlpResponse.RequestTooLarge,
        ).forEach { response ->
            var attempts = 0
            val exporter = initTelemetryExporter {
                attempts++
                response
            }
            exporter.withShutdown {
                exporter.export(listOf("data"))
                advanceTimeBy(5_000)
                assertEquals(1, attempts, "$response")
            }
        }
    }

    @Test
    fun testUnknownIsRetried() = runTest {
        var attempts = 0
        val exporter = initTelemetryExporter {
            attempts++
            OtlpResponse.Unknown
        }
        exporter.withShutdown {
            assertEquals(OperationResultCode.Failure, exporter.export(listOf("data")))
            advanceTimeBy(5_000)
            assertEquals(3, attempts)
        }
    }

    @Test
    fun testWorkersSurviveUnexpectedFailures() = runTest {
        // The jitter applied after a backoff runs outside the guarded export call. Failing it once
        // per worker used to stop all five workers, so nothing was exported again.
        val random = object : Random() {
            var failuresLeft = 5

            override fun nextBits(bitCount: Int): Int = 0

            override fun nextLong(from: Long, until: Long): Long {
                if (from == 0L && failuresLeft > 0) {
                    failuresLeft--
                    error("unexpected failure")
                }
                return from
            }
        }
        val errorHandler = FakeSdkErrorHandler()
        val gate = CompletableDeferred<Unit>()
        var calls = 0
        var inFlight = 0
        val exporter = initTelemetryExporter(random = random, sdkErrorHandler = errorHandler) {
            calls++
            if (calls == 1) {
                OtlpResponse.Unknown
            } else {
                inFlight++
                gate.await()
                OtlpResponse.Success
            }
        }
        exporter.withShutdown {
            exportInBackground(exporter, listOf("data"))
            advanceTimeBy(5_000)
            assertEquals(5, errorHandler.sdkCodeErrors.size)
            assertTrue(errorHandler.sdkCodeErrors.all { it.message == "OTLP export worker failed" })

            // Every worker must still be able to take an entry.
            repeat(4) { exportInBackground(exporter, listOf("more$it")) }
            advanceTimeBy(5_000)
            assertEquals(5, inFlight)

            gate.complete(Unit)
            assertEquals(OperationResultCode.Success, exporter.forceFlush())
        }
    }

    @Test
    fun testSuccessIsNotRetried() = runTest {
        var attempts = 0
        val exporter = initTelemetryExporter {
            attempts++
            OtlpResponse.Success
        }
        exporter.withShutdown {
            exporter.export(listOf("data"))
            advanceTimeBy(5_000)
            assertEquals(1, attempts)
        }
    }

    @Test
    fun testRetryableErrorExponentialBackoff() = runTest {
        val timestamps = mutableListOf<Long>()
        val maxAttempts = 4
        val initialDelayMs = 100L
        val maxIntervalMs = 1000L
        val exporter = initTelemetryExporter(
            initialDelayMs = initialDelayMs,
            maxAttemptIntervalMs = maxIntervalMs,
            maxAttempts = maxAttempts,
            random = Random(0),
        ) {
            timestamps += testScheduler.currentTime
            OtlpResponse.RetryableError(503, retryAfterMs = null, errorMessage = null)
        }
        exporter.withShutdown {
            exporter.export(listOf("data"))
            advanceTimeBy(5_000)

            assertEquals(maxAttempts, timestamps.size)

            val pollingIntervalMs = 100L
            val maxJitterMs = 100L
            var expectedBackoffMs = initialDelayMs
            timestamps.zipWithNext { previous, next -> next - previous }.forEach { delta ->
                val lowerBound = expectedBackoffMs / 2
                val upperExclusive = expectedBackoffMs + pollingIntervalMs + maxJitterMs
                assertTrue(
                    delta in lowerBound..<upperExclusive,
                    "backoff delta $delta outside [$lowerBound, $upperExclusive)",
                )
                expectedBackoffMs = (expectedBackoffMs * 2).coerceAtMost(maxIntervalMs)
            }
        }
    }

    @Test
    fun testBackoffIntervalIsRandomised() = runTest {
        val lowest = firstRetryDelayMs(pick = { from, _ -> from })
        val highest = firstRetryDelayMs(pick = { _, until -> until - 1 })
        assertTrue(lowest in 5_000L..<5_300L, "lowest delay $lowest")
        assertTrue(highest in 10_000L..<10_300L, "highest delay $highest")
    }

    @Test
    fun testRetryAfterIsNotRandomised() = runTest {
        val timestamps = recordRetryAfterAttempts(5_000, maxAttemptIntervalMs = 10_000)
        assertEquals(2, timestamps.size)
        assertTrue(timestamps[1] - timestamps[0] in 5_000L..<5_200L)
    }

    private suspend fun TestScope.firstRetryDelayMs(pick: (from: Long, until: Long) -> Long): Long {
        val random = object : Random() {
            override fun nextBits(bitCount: Int): Int = 0

            override fun nextLong(from: Long, until: Long): Long {
                if (from == 0L) {
                    return 0L
                }
                return pick(from, until)
            }
        }
        val timestamps = mutableListOf<Long>()
        val exporter = initTelemetryExporter(
            initialDelayMs = 10_000,
            maxAttemptIntervalMs = 60_000,
            maxAttempts = 2,
            random = random,
        ) {
            timestamps += testScheduler.currentTime
            OtlpResponse.RetryableError(503, retryAfterMs = null, errorMessage = null)
        }
        return exporter.withShutdown {
            exporter.export(listOf("data"))
            advanceTimeBy(60_000)
            assertEquals(2, timestamps.size)
            timestamps[1] - timestamps[0]
        }
    }

    @Test
    fun testHonorsRetryAfter() = runTest {
        val retryAfterMs = 5000L
        val timestamps = recordRetryAfterAttempts(retryAfterMs, maxAttemptIntervalMs = 10_000)
        assertEquals(2, timestamps.size)
        assertTrue(timestamps[1] - timestamps[0] in retryAfterMs..<(retryAfterMs + 200))
    }

    @Test
    fun testRetryAfterIsCappedAtMaxAttemptInterval() = runTest {
        val maxAttemptIntervalMs = 1000L
        val timestamps = recordRetryAfterAttempts(Long.MAX_VALUE, maxAttemptIntervalMs)
        assertEquals(2, timestamps.size)
        assertTrue(timestamps[1] - timestamps[0] in maxAttemptIntervalMs..<(maxAttemptIntervalMs + 200))
    }

    private suspend fun TestScope.recordRetryAfterAttempts(
        retryAfterMs: Long,
        maxAttemptIntervalMs: Long,
    ): List<Long> {
        val timestamps = mutableListOf<Long>()
        var attempts = 0
        val exporter = initTelemetryExporter(
            maxAttemptIntervalMs = maxAttemptIntervalMs,
            random = Random(0),
        ) {
            timestamps += testScheduler.currentTime
            if (attempts++ == 0) {
                OtlpResponse.RetryableError(429, retryAfterMs = retryAfterMs, errorMessage = null)
            } else {
                OtlpResponse.Success
            }
        }
        return exporter.withShutdown {
            exporter.export(listOf("data"))
            advanceTimeBy(10_000)
            timestamps
        }
    }

    @Test
    fun testExportFailsImmediatelyWhenQueueIsFull() = runTest {
        val gate = CompletableDeferred<Unit>()
        val exporter = initTelemetryExporter {
            gate.await()
            OtlpResponse.Success
        }
        exporter.withShutdown {
            val queued = List(MAX_QUEUE_ENTRIES) {
                exportInBackground(exporter, listOf("data"))
            }
            val start = currentTime
            assertEquals(OperationResultCode.Failure, exporter.export(listOf("overflow")))
            assertEquals(start, currentTime)

            // Capacity is restored once queued entries complete.
            gate.complete(Unit)
            testScheduler.advanceUntilIdle()
            assertTrue(queued.all { it.await() == OperationResultCode.Success })
            assertEquals(OperationResultCode.Success, exporter.export(listOf("data")))
        }
    }

    @Test
    fun testShutdownSkipsDrainWhenBlockedPastDeadline() = runTest {
        var attempts = 0
        val exporter = initTelemetryExporter(maxAttemptIntervalMs = 60_000, maxAttempts = 5) {
            attempts++
            OtlpResponse.RetryableError(503, retryAfterMs = 30_000, errorMessage = null)
        }
        exportInBackground(exporter, listOf("data"))
        advanceTimeBy(100)

        val start = testScheduler.currentTime
        assertEquals(OperationResultCode.Failure, exporter.shutdown())
        assertEquals(start, testScheduler.currentTime)
        assertEquals(1, attempts)
    }

    @Test
    fun testShutdownDrainsWhenBackoffEndsBeforeDeadline() = runTest {
        var attempts = 0
        val exporter = initTelemetryExporter(maxAttemptIntervalMs = 60_000, random = Random(0)) {
            if (attempts++ == 0) {
                OtlpResponse.RetryableError(503, retryAfterMs = 1000, errorMessage = null)
            } else {
                OtlpResponse.Success
            }
        }
        exportInBackground(exporter, listOf("data"))
        advanceTimeBy(100)

        assertEquals(OperationResultCode.Success, exporter.shutdown())
        assertEquals(2, attempts)
    }

    @Test
    fun testShutdownIsBoundedByCallerDeadline() = runTest {
        var exportCancelled = false
        val exporter = initTelemetryExporter {
            try {
                awaitCancellation()
            } finally {
                exportCancelled = true
            }
        }
        exportInBackground(exporter, listOf("data"))
        advanceTimeBy(100)

        val start = testScheduler.currentTime
        val result = withTimeoutOrNull(1000) { exporter.shutdown() }
        assertNull(result)
        assertEquals(start + 1000, testScheduler.currentTime)
        assertTrue(exportCancelled)
    }

    @Test
    fun testShutdownWaitsForInFlightEntryWhileBlocked() = runTest {
        var delivered = false
        val exporter = initTelemetryExporter(maxAttemptIntervalMs = 60_000, maxAttempts = 5) { batch ->
            if (batch == listOf("blocked")) {
                delay(50)
                OtlpResponse.RetryableError(503, retryAfterMs = 30_000, errorMessage = null)
            } else {
                delay(2000)
                delivered = true
                OtlpResponse.Success
            }
        }
        exportInBackground(exporter, listOf("blocked"))
        exportInBackground(exporter, listOf("in-flight"))
        advanceTimeBy(100)

        val start = testScheduler.currentTime
        assertEquals(OperationResultCode.Failure, exporter.shutdown())
        assertTrue(delivered)
        assertEquals(start + 5000, testScheduler.currentTime)
    }

    @Test
    fun testShutdownSucceedsWithEmptyQueueWhileBlocked() = runTest {
        val exporter = initTelemetryExporter(maxAttemptIntervalMs = 60_000, maxAttempts = 1) {
            OtlpResponse.RetryableError(503, retryAfterMs = 30_000, errorMessage = null)
        }
        exportInBackground(exporter, listOf("data"))
        advanceTimeBy(100)

        assertEquals(OperationResultCode.Success, exporter.shutdown())
    }

    @Test
    fun testShutdownTimesOutWhenExportHangs() = runTest {
        val exporter = initTelemetryExporter { awaitCancellation() }
        exportInBackground(exporter, listOf("data"))
        advanceTimeBy(100)

        val start = testScheduler.currentTime
        assertEquals(OperationResultCode.Failure, exporter.shutdown())
        assertEquals(start + 5000, testScheduler.currentTime)
    }

    @Test
    fun testForceFlushWithEmptyQueueReturnsImmediately() = runTest {
        initTelemetryExporter().withShutdown { exporter ->
            val start = currentTime
            assertEquals(OperationResultCode.Success, exporter.forceFlush())
            assertEquals(start, currentTime)
        }
    }

    @Test
    fun testForceFlushWaitsForSlowExport() = runTest {
        var delivered = false
        val exporter = initTelemetryExporter {
            delay(2000)
            delivered = true
            OtlpResponse.Success
        }
        exporter.withShutdown {
            exportInBackground(exporter, listOf("data"))
            val start = currentTime
            assertEquals(OperationResultCode.Success, exporter.forceFlush())
            assertTrue(delivered)
            assertEquals(start + 2000, currentTime)
        }
    }

    @Test
    fun testForceFlushFailsAtDeadlineWhenEndpointKeepsFailing() = runTest {
        val exporter = initTelemetryExporter(maxAttemptIntervalMs = 500, maxAttempts = 1000) {
            OtlpResponse.RetryableError(503, retryAfterMs = null, errorMessage = null)
        }
        exporter.withShutdown {
            exportInBackground(exporter, listOf("data"))
            val start = currentTime
            assertEquals(OperationResultCode.Failure, exporter.forceFlush())
            assertEquals(start + 5000, currentTime)
        }
    }

    @Test
    fun testForceFlushFailsWhenRetriesAreExhausted() = runTest {
        val exporter = initTelemetryExporter(maxAttempts = 3) {
            OtlpResponse.RetryableError(503, retryAfterMs = null, errorMessage = null)
        }
        exporter.withShutdown {
            exportInBackground(exporter, listOf("data"))
            val start = currentTime
            assertEquals(OperationResultCode.Failure, exporter.forceFlush())
            assertTrue(currentTime < start + 5000)
        }
    }

    @Test
    fun testForceFlushFailsOnTerminalError() = runTest {
        val exporter = initTelemetryExporter { OtlpResponse.ClientError(400, null) }
        exporter.withShutdown {
            exportInBackground(exporter, listOf("data"))
            val start = currentTime
            assertEquals(OperationResultCode.Failure, exporter.forceFlush())
            assertEquals(start, currentTime)
        }
    }

    @Test
    fun testForceFlushFailsImmediatelyWhenBlockedPastDeadline() = runTest {
        val exporter = initTelemetryExporter(maxAttemptIntervalMs = 60_000, maxAttempts = 5) {
            OtlpResponse.RetryableError(503, retryAfterMs = 30_000, errorMessage = null)
        }
        exporter.withShutdown {
            exportInBackground(exporter, listOf("data"))
            advanceTimeBy(100)
            val start = currentTime
            assertEquals(OperationResultCode.Failure, exporter.forceFlush())
            assertEquals(start, currentTime)
        }
    }

    @Test
    fun testForceFlushDoesNotWaitForLaterEntries() = runTest {
        val exporter = initTelemetryExporter { batch ->
            val delayMs = when (batch) {
                listOf("early") -> 1000L
                else -> 4000L
            }
            delay(delayMs)
            when (batch) {
                listOf("early") -> OtlpResponse.Success
                else -> OtlpResponse.ClientError(400, null)
            }
        }
        exporter.withShutdown {
            exportInBackground(exporter, listOf("early"))
            val start = currentTime
            val flush = async { exporter.forceFlush() }
            runCurrent()
            exportInBackground(exporter, listOf("late"))
            assertEquals(OperationResultCode.Success, flush.await())
            assertEquals(start + 1000, currentTime)
        }
    }

    @Test
    fun testForceFlushWaitsForEntriesFinishingOutOfOrder() = runTest {
        val exporter = initTelemetryExporter { batch ->
            val delayMs = when (batch) {
                listOf("slow") -> 3000L
                else -> 100L
            }
            delay(delayMs)
            OtlpResponse.Success
        }
        exporter.withShutdown {
            exportInBackground(exporter, listOf("slow"))
            exportInBackground(exporter, listOf("fast"))
            val start = currentTime
            assertEquals(OperationResultCode.Success, exporter.forceFlush())
            assertEquals(start + 3000, currentTime)
        }
    }

    @Test
    fun testForceFlushFailsWhenOneOfSeveralEntriesFails() = runTest {
        val exporter = initTelemetryExporter { batch ->
            when (batch) {
                listOf("fails") -> {
                    delay(100)
                    OtlpResponse.ClientError(400, null)
                }

                else -> {
                    delay(1000)
                    OtlpResponse.Success
                }
            }
        }
        exporter.withShutdown {
            exportInBackground(exporter, listOf("fails"))
            exportInBackground(exporter, listOf("succeeds"))
            val start = currentTime
            assertEquals(OperationResultCode.Failure, exporter.forceFlush())
            assertEquals(start + 1000, currentTime)
        }
    }

    @Test
    fun testConcurrentForceFlushesTrackTheirOwnEntries() = runTest {
        val exporter = initTelemetryExporter { batch ->
            when (batch) {
                listOf("first") -> {
                    delay(1000)
                    OtlpResponse.Success
                }

                else -> {
                    delay(2000)
                    OtlpResponse.ClientError(400, null)
                }
            }
        }
        exporter.withShutdown {
            exportInBackground(exporter, listOf("first"))
            val firstFlush = async { exporter.forceFlush() }
            runCurrent()
            exportInBackground(exporter, listOf("second"))
            val secondFlush = async { exporter.forceFlush() }
            assertEquals(OperationResultCode.Success, firstFlush.await())
            assertEquals(OperationResultCode.Failure, secondFlush.await())
        }
    }

    @Test
    fun testForceFlushWaitsForBackoffEndingBeforeDeadline() = runTest {
        var attempts = 0
        val exporter = initTelemetryExporter(maxAttemptIntervalMs = 60_000, random = Random(0)) {
            if (attempts++ == 0) {
                OtlpResponse.RetryableError(503, retryAfterMs = 4000, errorMessage = null)
            } else {
                OtlpResponse.Success
            }
        }
        exporter.withShutdown {
            exportInBackground(exporter, listOf("data"))
            advanceTimeBy(100)
            assertEquals(OperationResultCode.Success, exporter.forceFlush())
            assertEquals(2, attempts)
        }
    }

    @Test
    fun testForceFlushWaitsForInFlightEntryWhileBlocked() = runTest {
        val exporter = initTelemetryExporter(maxAttemptIntervalMs = 60_000, maxAttempts = 1) { batch ->
            when (batch) {
                listOf("blocks") -> {
                    delay(50)
                    OtlpResponse.RetryableError(503, retryAfterMs = 30_000, errorMessage = null)
                }

                else -> {
                    delay(2000)
                    OtlpResponse.Success
                }
            }
        }
        exporter.withShutdown {
            exportInBackground(exporter, listOf("blocks"))
            exportInBackground(exporter, listOf("in-flight"))
            advanceTimeBy(100)
            val start = currentTime
            assertEquals(OperationResultCode.Success, exporter.forceFlush())
            assertTrue(currentTime > start)
        }
    }

    @Test
    fun testForceFlushFailsWhenShutdownDiscardsEntries() = runTest {
        val exporter = initTelemetryExporter(maxAttemptIntervalMs = 60_000, maxAttempts = 5) {
            delay(100)
            OtlpResponse.RetryableError(503, retryAfterMs = 30_000, errorMessage = null)
        }
        exportInBackground(exporter, listOf("data"))
        runCurrent()
        val start = currentTime
        val flush = async { exporter.forceFlush() }
        runCurrent()
        advanceTimeBy(150)

        assertEquals(OperationResultCode.Failure, exporter.shutdown())
        assertEquals(OperationResultCode.Failure, flush.await())
        assertTrue(currentTime < start + 5000)
    }

    @Test
    fun testForceFlushSucceedsWhenShutdownDrains() = runTest {
        val exporter = initTelemetryExporter {
            delay(1000)
            OtlpResponse.Success
        }
        exportInBackground(exporter, listOf("data"))
        runCurrent()
        val flush = async { exporter.forceFlush() }
        runCurrent()

        assertEquals(OperationResultCode.Success, exporter.shutdown())
        assertEquals(OperationResultCode.Success, flush.await())
    }

    @Test
    fun testExportDoesNotPropagateExportActionFailure() = runTest {
        val throwingExporter = initTelemetryExporter(
            initialDelayMs = 1,
            maxAttemptIntervalMs = 1,
            maxAttempts = 1,
            exportAction = { error("network unreachable") },
        )
        throwingExporter.withShutdown {
            // The failure occurs on a background coroutine whose scope has a CoroutineExceptionHandler,
            // so it must not propagate to the caller nor crash the process. The caller sees a failed export.
            assertEquals(OperationResultCode.Failure, throwingExporter.export(listOf("data")))
        }
    }
}
