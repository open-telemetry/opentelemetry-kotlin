package io.opentelemetry.kotlin.export

import io.opentelemetry.kotlin.error.NoopSdkErrorHandler
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Tests that one export timeout covers every attempt to send a batch, and that export() reports the result.
 */
@OptIn(ExperimentalCoroutinesApi::class)
internal class TelemetryExporterTimeoutTest {

    private fun TestScope.initTelemetryExporter(
        maxAttemptIntervalMs: Long = 1000,
        maxAttempts: Int = 3,
        exportTimeoutMs: Long = 0,
        exportAction: suspend (List<String>) -> OtlpResponse,
    ) = TelemetryExporter(
        initialDelayMs = 100,
        maxAttemptIntervalMs = maxAttemptIntervalMs,
        maxAttempts = maxAttempts,
        sdkErrorHandler = NoopSdkErrorHandler,
        coroutineContext = StandardTestDispatcher(testScheduler),
        timeSource = testScheduler.timeSource,
        exportTimeoutMs = exportTimeoutMs,
        exportAction = exportAction,
    )

    @Test
    fun testExportWaitsForDelivery() = runTest {
        val exporter = initTelemetryExporter(exportTimeoutMs = 10_000) {
            delay(2000)
            OtlpResponse.Success
        }
        exporter.withShutdown {
            val start = currentTime
            assertEquals(OperationResultCode.Success, exporter.export(listOf("data")))
            assertEquals(start + 2000, currentTime)
        }
    }

    @Test
    fun testExportSucceedsAfterRetryWithinTimeout() = runTest {
        var attempts = 0
        val exporter = initTelemetryExporter(exportTimeoutMs = 1000) {
            if (attempts++ == 0) {
                OtlpResponse.RetryableError(503, retryAfterMs = 200, errorMessage = null)
            } else {
                OtlpResponse.Success
            }
        }
        exporter.withShutdown {
            assertEquals(OperationResultCode.Success, exporter.export(listOf("data")))
            assertEquals(2, attempts)
        }
    }

    @Test
    fun testExportTimeoutCoversAllRetries() = runTest {
        var attempts = 0
        val exporter = initTelemetryExporter(maxAttempts = 1000, exportTimeoutMs = 1000) {
            attempts++
            delay(50)
            OtlpResponse.RetryableError(503, retryAfterMs = null, errorMessage = null)
        }
        exporter.withShutdown {
            val start = currentTime
            assertEquals(OperationResultCode.Failure, exporter.export(listOf("data")))
            assertTrue(currentTime <= start + 1000, "export took ${currentTime - start}ms")
            assertTrue(attempts > 1, "attempts $attempts")

            // No further attempts are made once the export has failed.
            val attemptsAtFailure = attempts
            advanceTimeBy(10_000)
            assertEquals(attemptsAtFailure, attempts)
            assertEquals(OperationResultCode.Success, exporter.forceFlush())
        }
    }

    @Test
    fun testExportFailsWithoutWaitingWhenBackoffEndsAfterTimeout() = runTest {
        var attempts = 0
        val exporter = initTelemetryExporter(maxAttemptIntervalMs = 60_000, maxAttempts = 5, exportTimeoutMs = 10_000) {
            attempts++
            OtlpResponse.RetryableError(503, retryAfterMs = 30_000, errorMessage = null)
        }
        exporter.withShutdown {
            val start = currentTime
            assertEquals(OperationResultCode.Failure, exporter.export(listOf("data")))
            assertEquals(start, currentTime)
            assertEquals(1, attempts)
        }
    }

    @Test
    fun testExportTimeoutCancelsSlowAttemptWithoutBackingOff() = runTest {
        var cancelled = false
        val exporter = initTelemetryExporter(exportTimeoutMs = 1000) { batch ->
            if (batch == listOf("slow")) {
                try {
                    awaitCancellation()
                } finally {
                    cancelled = true
                }
            } else {
                OtlpResponse.Success
            }
        }
        exporter.withShutdown {
            val start = currentTime
            assertEquals(OperationResultCode.Failure, exporter.export(listOf("slow")))
            assertEquals(start + 1000, currentTime)
            runCurrent()
            assertTrue(cancelled)

            // The endpoint isn't backed off, so the next export goes out straight away.
            assertEquals(OperationResultCode.Success, exporter.export(listOf("fast")))
            assertEquals(start + 1000, currentTime)
        }
    }

    @Test
    fun testCancelledExportIsNotRetried() = runTest {
        var attempts = 0
        val exporter = initTelemetryExporter {
            attempts++
            delay(100)
            OtlpResponse.RetryableError(503, retryAfterMs = null, errorMessage = null)
        }
        exporter.withShutdown {
            assertNull(withTimeoutOrNull(50) { exporter.export(listOf("data")) })
            advanceTimeBy(10_000)
            assertEquals(1, attempts)
            assertEquals(OperationResultCode.Success, exporter.forceFlush())
        }
    }

    @Test
    fun testCancelledPendingExportIsDropped() = runTest {
        val attempted = mutableListOf<List<String>>()
        val exporter = initTelemetryExporter(maxAttemptIntervalMs = 60_000) { batch ->
            attempted += batch
            OtlpResponse.RetryableError(503, retryAfterMs = 30_000, errorMessage = null)
        }
        exporter.withShutdown {
            exportInBackground(exporter, listOf("blocks"))
            advanceTimeBy(100)
            // The endpoint is backed off, so this entry is still waiting to be sent when the caller gives up.
            assertNull(withTimeoutOrNull(1000) { exporter.export(listOf("dropped")) })
            advanceTimeBy(60_000)
            assertTrue(attempted.isNotEmpty())
            assertTrue(attempted.none { it == listOf("dropped") })
        }
    }

    @Test
    fun testExportFailsWhenShutdownDiscardsEntry() = runTest {
        val exporter = initTelemetryExporter { awaitCancellation() }
        val result = exportInBackground(exporter, listOf("data"))
        advanceTimeBy(100)

        assertEquals(OperationResultCode.Failure, exporter.shutdown())
        assertEquals(OperationResultCode.Failure, result.await())
    }
}
