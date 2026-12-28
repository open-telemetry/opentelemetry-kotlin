package io.opentelemetry.kotlin.export

import io.opentelemetry.kotlin.error.SdkError
import io.opentelemetry.kotlin.error.SdkErrorHandler
import io.opentelemetry.kotlin.logging.export.OtlpFileLogRecordExporter
import io.opentelemetry.kotlin.tracing.export.OtlpFileSpanExporter
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

internal class OtlpFileExporterLifecycleErrorsJvmTest {

    @Test
    fun testRepeatedForceFlushSharesOneBlockedFlush() {
        for (logs in listOf(false, true)) {
            val sink = ControlledSink(blockFlush = true)
            val handle = makeHandle(sink, logs, SHORT_TIMEOUT_MS)
            try {
                runBlocking {
                    repeat(REPEATED_CALLS) {
                        val result = withTimeout(WAIT_MS) { handle.flush() }
                        assertEquals(OperationResultCode.Failure, result)
                        assertTrue(sink.entered.await(WAIT_SECONDS, TimeUnit.SECONDS))
                        assertEquals(1, sink.flushes.get())
                        assertEquals(1, lifecycleJobs(sink.exporter), "repeated flushes launched extra jobs")
                    }
                    assertEquals(1L, sink.release.count)

                    sink.release.countDown()
                    awaitCondition { field(sink.exporter, "inFlightFlush") == null }
                    awaitCondition { lifecycleJobs(sink.exporter) == 0 }
                    assertEquals(1, sink.flushes.get(), "a coalesced flush ran again after release")

                    assertEquals(OperationResultCode.Success, handle.flush())
                    assertEquals(2, sink.flushes.get())
                    assertTrue(sink.errors.isEmpty())
                }
            } finally {
                sink.release.countDown()
                runBlocking { handle.shutdown() }
            }
        }
    }

    @Test
    fun testRepeatedShutdownStartsOnlyOneClose() {
        for (logs in listOf(false, true)) {
            val sink = ControlledSink(blockClose = true)
            val handle = makeHandle(sink, logs, SHORT_TIMEOUT_MS)
            try {
                runBlocking {
                    repeat(REPEATED_CALLS) {
                        assertEquals(OperationResultCode.Failure, withTimeout(WAIT_MS) { handle.shutdown() })
                        assertTrue(sink.entered.await(WAIT_SECONDS, TimeUnit.SECONDS))
                        sink.exporter.requestClose()
                        assertEquals(1, lifecycleJobs(sink.exporter), "repeated shutdowns launched extra jobs")
                    }
                    assertEquals(1, sink.closes.get())

                    sink.release.countDown()
                    awaitCondition { lifecycleScopeCancelled(sink.exporter) }
                    assertEquals(OperationResultCode.Success, handle.shutdown())
                    sink.exporter.requestClose()
                    assertEquals(1, sink.closes.get())
                    assertEquals(1, sink.flushes.get())
                }
            } finally {
                sink.release.countDown()
            }
        }
    }

    @Test
    fun testFlushFailureAfterTimeoutIsReportedOnce() = checkLateFailure(Operation.FLUSH, cancel = false)

    @Test
    fun testFlushFailureAfterCancellationIsReportedOnce() = checkLateFailure(Operation.FLUSH, cancel = true)

    @Test
    fun testShutdownFlushFailureAfterTimeoutIsReportedOnce() =
        checkLateFailure(Operation.SHUTDOWN_FLUSH, cancel = false)

    @Test
    fun testShutdownFlushFailureAfterCancellationIsReportedOnce() =
        checkLateFailure(Operation.SHUTDOWN_FLUSH, cancel = true)

    @Test
    fun testCloseFailureAfterTimeoutIsReportedOnce() = checkLateFailure(Operation.CLOSE, cancel = false)

    @Test
    fun testCloseFailureAfterCancellationIsReportedOnce() = checkLateFailure(Operation.CLOSE, cancel = true)

    @Test
    fun testShutdownReportsBothFlushAndCloseFailures() {
        for (logs in listOf(false, true)) {
            val sink = ControlledSink(failFlush = true, failClose = true)
            val handle = makeHandle(sink, logs, SHORT_TIMEOUT_MS)
            runBlocking {
                assertEquals(OperationResultCode.Failure, handle.shutdown())
                assertEquals(1, sink.closes.get())
                assertEquals(listOf("flush boom", "close boom"), sink.causes())

                assertEquals(OperationResultCode.Failure, handle.shutdown())
                assertEquals(listOf("flush boom", "close boom"), sink.causes())
                assertEquals(1, sink.closes.get())
                awaitCondition { lifecycleScopeCancelled(sink.exporter) }
            }
        }
    }

    private fun checkLateFailure(operation: Operation, cancel: Boolean) {
        for (logs in listOf(false, true)) {
            val sink = ControlledSink(
                blockFlush = operation != Operation.CLOSE,
                blockClose = operation == Operation.CLOSE,
                failFlush = operation != Operation.CLOSE,
                failClose = operation == Operation.CLOSE,
            )
            val handle = makeHandle(sink, logs, if (cancel) { WAIT_MS } else { SHORT_TIMEOUT_MS })
            val call: suspend () -> OperationResultCode =
                if (operation == Operation.FLUSH) { handle.flush } else { handle.shutdown }
            try {
                runBlocking {
                    if (cancel) {
                        val job = launch { call() }
                        awaitCondition { sink.entered.count == 0L }
                        withTimeout(WAIT_MS) { job.cancelAndJoin() }
                        assertTrue(job.isCancelled)
                    } else {
                        assertEquals(OperationResultCode.Failure, withTimeout(WAIT_MS) { call() })
                        assertTrue(sink.entered.await(WAIT_SECONDS, TimeUnit.SECONDS))
                    }
                    assertTrue(sink.errors.isEmpty(), "failure reported before the sink was released")

                    sink.release.countDown()
                    awaitCondition { sink.errors.isNotEmpty() }
                    if (operation == Operation.FLUSH) {
                        awaitCondition { field(sink.exporter, "inFlightFlush") == null }
                        awaitCondition { lifecycleJobs(sink.exporter) == 0 }
                    } else {
                        awaitCondition { lifecycleScopeCancelled(sink.exporter) }
                        assertEquals(1, sink.closes.get())
                    }
                    delay(SETTLE_MS)

                    val expected = if (operation == Operation.CLOSE) { "close boom" } else { "flush boom" }
                    assertEquals(listOf(expected), sink.causes())
                    assertTrue(sink.errors.single() is SdkError.SdkCodeError)
                }
            } finally {
                sink.release.countDown()
                if (operation == Operation.FLUSH) {
                    // Avoid another failure from the final flush during cleanup.
                    sink.failFlush = false
                    runBlocking { handle.shutdown() }
                }
            }
        }
    }

    private enum class Operation { FLUSH, SHUTDOWN_FLUSH, CLOSE }

    private class Handle(
        val flush: suspend () -> OperationResultCode,
        val shutdown: suspend () -> OperationResultCode,
    )

    private fun makeHandle(sink: ControlledSink, logs: Boolean, timeoutMs: Long): Handle {
        val fileExporter = sink.create(timeoutMs)
        return if (logs) {
            val exporter = OtlpFileLogRecordExporter(
                fileExporter = fileExporter,
                initialDelayMs = 3,
                maxAttemptIntervalMs = 5,
                maxAttempts = 3,
                sdkErrorHandler = sink.handler,
            )
            Handle({ exporter.forceFlush() }, { exporter.shutdown() })
        } else {
            val exporter = OtlpFileSpanExporter(
                fileExporter = fileExporter,
                initialDelayMs = 3,
                maxAttemptIntervalMs = 5,
                maxAttempts = 3,
                sdkErrorHandler = sink.handler,
            )
            Handle({ exporter.forceFlush() }, { exporter.shutdown() })
        }
    }

    private class ControlledSink(
        private val blockFlush: Boolean = false,
        private val blockClose: Boolean = false,
        @Volatile var failFlush: Boolean = false,
        private val failClose: Boolean = false,
    ) {
        val entered = CountDownLatch(1)
        val release = CountDownLatch(1)
        val flushes = AtomicInteger()
        val closes = AtomicInteger()
        val errors = CopyOnWriteArrayList<SdkError>()
        val handler = SdkErrorHandler { errors.add(it) }
        lateinit var exporter: OtlpFileExporter

        fun create(timeoutMs: Long): OtlpFileExporter {
            exporter = OtlpFileExporter(
                flushSink = {
                    val count = flushes.incrementAndGet()
                    if (blockFlush && count == 1) {
                        hold()
                    }
                    if (failFlush) {
                        error("flush boom")
                    }
                },
                closeSink = {
                    closes.incrementAndGet()
                    if (blockClose) {
                        hold()
                    }
                    if (failClose) {
                        error("close boom")
                    }
                },
                lifecycleTimeoutMs = timeoutMs,
            )
            return exporter
        }

        fun causes(): List<String?> = errors.map {
            when (it) {
                is SdkError.SdkCodeError -> it.cause.message
                is SdkError.UserCodeError -> it.cause.message
                is SdkError.ApiMisuse -> it.message
            }
        }

        private fun hold() {
            entered.countDown()
            check(release.await(WAIT_SECONDS * 3, TimeUnit.SECONDS))
        }
    }

    private fun field(exporter: OtlpFileExporter, name: String): Any? {
        val field = OtlpFileExporter::class.java.getDeclaredField(name)
        field.isAccessible = true
        return field.get(exporter)
    }

    private fun lifecycleJobs(exporter: OtlpFileExporter): Int =
        (field(exporter, "lifecycleJob") as Job).children.count()

    private fun lifecycleScopeCancelled(exporter: OtlpFileExporter): Boolean =
        (field(exporter, "lifecycleJob") as Job).isCancelled

    private suspend fun awaitCondition(condition: () -> Boolean) {
        withTimeout(WAIT_MS) {
            while (!condition()) {
                delay(POLL_MS)
            }
        }
    }

    private companion object {
        const val REPEATED_CALLS = 5
        const val SHORT_TIMEOUT_MS = 200L
        const val WAIT_SECONDS = 10L
        const val WAIT_MS = 10_000L
        const val POLL_MS = 10L
        const val SETTLE_MS = 50L
    }
}
