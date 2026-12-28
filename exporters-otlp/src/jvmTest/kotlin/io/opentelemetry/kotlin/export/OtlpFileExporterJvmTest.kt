package io.opentelemetry.kotlin.export

import io.opentelemetry.kotlin.Clock
import io.opentelemetry.kotlin.clock.FakeClock
import io.opentelemetry.kotlin.error.NoopSdkErrorHandler
import io.opentelemetry.kotlin.init.ExportConfigDsl
import io.opentelemetry.kotlin.logging.data.FakeLogRecordData
import io.opentelemetry.kotlin.logging.export.OtlpFileLogRecordExporter
import io.opentelemetry.kotlin.logging.export.otlpFileLogRecordExporter
import io.opentelemetry.kotlin.tracing.data.FakeSpanData
import io.opentelemetry.kotlin.tracing.export.OtlpFileSpanExporter
import io.opentelemetry.kotlin.tracing.export.otlpFileSpanExporter
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.ByteArrayOutputStream
import java.io.PrintStream
import java.nio.file.Files
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlin.coroutines.CoroutineContext
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

internal class OtlpFileExporterJvmTest {

    @Test
    fun testSpanFileExporterAppendsJsonLines() = runBlocking {
        val file = Files.createTempFile("otlp-spans", ".jsonl")
        try {
            val exporter = fakeConfig().otlpFileSpanExporter {
                sink = { error("sink must not be called when filePath is set") }
                filePath = file.toString()
            }
            assertEquals(
                OperationResultCode.Success,
                exporter.export(listOf(FakeSpanData(), FakeSpanData())),
            )
            assertEquals(
                OperationResultCode.Success,
                exporter.export(listOf(FakeSpanData())),
            )
            assertEquals(OperationResultCode.Success, exporter.shutdown())

            val contents = Files.readString(file)
            assertTrue(contents.endsWith("\n"))
            val lines = contents.split("\n").dropLast(1)
            assertEquals(3, lines.size)
            lines.forEach { line ->
                val root = assertIs<JsonObject>(Json.parseToJsonElement(line))
                val resourceSpans = root.getValue("resourceSpans").jsonArray.single().jsonObject
                val scopeSpans = resourceSpans.getValue("scopeSpans").jsonArray.single().jsonObject
                val span = scopeSpans.getValue("spans").jsonArray.single().jsonObject
                assertIs<JsonObject>(span.getValue("status"))
                assertTrue(span.getValue("startTimeUnixNano").jsonPrimitive.isString)
                assertEquals(1, span.getValue("kind").jsonPrimitive.int)
            }
        } finally {
            Files.deleteIfExists(file)
        }
    }

    @Test
    fun testLogRecordFileExporterAppendsJsonLines() = runBlocking {
        val file = Files.createTempFile("otlp-logs", ".jsonl")
        try {
            val exporter = fakeConfig().otlpFileLogRecordExporter {
                filePath = file.toString()
            }
            assertEquals(
                OperationResultCode.Success,
                exporter.export(listOf(FakeLogRecordData(), FakeLogRecordData())),
            )
            assertEquals(OperationResultCode.Success, exporter.shutdown())

            val contents = Files.readString(file)
            assertTrue(contents.endsWith("\n"))
            val lines = contents.split("\n").dropLast(1)
            assertEquals(2, lines.size)
            lines.forEach { line ->
                val root = assertIs<JsonObject>(Json.parseToJsonElement(line))
                val resourceLogs = root.getValue("resourceLogs").jsonArray.single().jsonObject
                val scopeLogs = resourceLogs.getValue("scopeLogs").jsonArray.single().jsonObject
                val logRecord = scopeLogs.getValue("logRecords").jsonArray.single().jsonObject
                assertEquals(
                    "Hello, World!",
                    logRecord.getValue("body").jsonObject.getValue("stringValue").jsonPrimitive.content,
                )
                assertTrue(logRecord.getValue("timeUnixNano").jsonPrimitive.isString)
            }
        } finally {
            Files.deleteIfExists(file)
        }
    }

    @Test
    fun testDefaultSpanExporterWritesOtlpJsonToStdout() = runBlocking {
        val lines = captureStdout {
            val exporter = fakeConfig().otlpFileSpanExporter()
            assertEquals(OperationResultCode.Success, exporter.export(listOf(FakeSpanData(), FakeSpanData())))
            assertEquals(OperationResultCode.Success, exporter.export(listOf(FakeSpanData())))
            assertEquals(OperationResultCode.Success, exporter.forceFlush())
            assertEquals(OperationResultCode.Success, exporter.shutdown())
        }
        assertEquals(3, lines.size)
        lines.forEach { line ->
            val root = assertIs<JsonObject>(Json.parseToJsonElement(line))
            val resourceSpans = root.getValue("resourceSpans").jsonArray.single().jsonObject
            val scopeSpans = resourceSpans.getValue("scopeSpans").jsonArray.single().jsonObject
            val span = scopeSpans.getValue("spans").jsonArray.single().jsonObject
            assertTrue(span.getValue("startTimeUnixNano").jsonPrimitive.isString)
        }
    }

    @Test
    fun testDefaultLogRecordExporterWritesOtlpJsonToStdout() = runBlocking {
        val lines = captureStdout {
            val exporter = fakeConfig().otlpFileLogRecordExporter()
            assertEquals(
                OperationResultCode.Success,
                exporter.export(listOf(FakeLogRecordData(), FakeLogRecordData())),
            )
            assertEquals(OperationResultCode.Success, exporter.forceFlush())
            assertEquals(OperationResultCode.Success, exporter.shutdown())
        }
        assertEquals(2, lines.size)
        lines.forEach { line ->
            val root = assertIs<JsonObject>(Json.parseToJsonElement(line))
            val resourceLogs = root.getValue("resourceLogs").jsonArray.single().jsonObject
            val scopeLogs = resourceLogs.getValue("scopeLogs").jsonArray.single().jsonObject
            val logRecord = scopeLogs.getValue("logRecords").jsonArray.single().jsonObject
            assertEquals(
                "Hello, World!",
                logRecord.getValue("body").jsonObject.getValue("stringValue").jsonPrimitive.content,
            )
        }
    }

    @Test
    fun testSinkCallsNeverOverlap() {
        val firstSinkEntered = CountDownLatch(1)
        val releaseFirstSink = CountDownLatch(1)
        val workersStarted = CountDownLatch(WORKER_COUNT)
        val activeSinkCalls = AtomicInteger()
        val overlappingSinkCalls = AtomicInteger()
        val completedSinkCalls = AtomicInteger()

        val exporter = OtlpFileExporter(sink = { _ ->
            if (activeSinkCalls.incrementAndGet() > 1) {
                overlappingSinkCalls.incrementAndGet()
            }
            if (completedSinkCalls.get() == 0) {
                firstSinkEntered.countDown()
                check(releaseFirstSink.await(TIMEOUT_SECONDS, TimeUnit.SECONDS))
            }
            activeSinkCalls.decrementAndGet()
            completedSinkCalls.incrementAndGet()
        })

        val pool = Executors.newFixedThreadPool(WORKER_COUNT + 1)
        try {
            val first = pool.submit { exporter.exportTelemetry(listOf("first")) }
            assertTrue(firstSinkEntered.await(TIMEOUT_SECONDS, TimeUnit.SECONDS))

            val workers = (1..WORKER_COUNT).map { index ->
                pool.submit {
                    workersStarted.countDown()
                    exporter.exportTelemetry(listOf("worker-$index"))
                }
            }
            assertTrue(workersStarted.await(TIMEOUT_SECONDS, TimeUnit.SECONDS))
            // Give the workers time to reach the sink while the first call is still held open.
            Thread.sleep(HELD_SINK_WAIT_MS)
            assertEquals(1, activeSinkCalls.get(), "Another sink call started while the first was held")

            releaseFirstSink.countDown()
            first.get(TIMEOUT_SECONDS, TimeUnit.SECONDS)
            workers.forEach { it.get(TIMEOUT_SECONDS, TimeUnit.SECONDS) }

            assertEquals(0, overlappingSinkCalls.get())
            assertEquals(WORKER_COUNT + 1, completedSinkCalls.get())
        } finally {
            releaseFirstSink.countDown()
            pool.shutdownNow()
        }
    }

    @Test
    fun testForceFlushDoesNotHangOnBlockedSink() {
        val held = HeldSink()
        val exporter = spanExporter(held)
        try {
            runBlocking {
                exporter.export(listOf(FakeSpanData()))
                assertTrue(held.entered.await(TIMEOUT_SECONDS, TimeUnit.SECONDS))

                val result = withTimeout(LIFECYCLE_WAIT_MS) { exporter.forceFlush() }

                assertEquals(OperationResultCode.Failure, result)
                assertEquals(0, held.closed.get(), "sink closed while the write was still blocked")
            }
        } finally {
            held.release.countDown()
            runBlocking { exporter.shutdown() }
        }
    }

    @Test
    fun testShutdownDoesNotHangOnBlockedSinkAndClosesItAfterwards() {
        val held = HeldSink()
        val exporter = logExporter(held)
        try {
            runBlocking {
                exporter.export(listOf(FakeLogRecordData()))
                assertTrue(held.entered.await(TIMEOUT_SECONDS, TimeUnit.SECONDS))

                val result = withTimeout(LIFECYCLE_WAIT_MS) { exporter.shutdown() }

                assertEquals(OperationResultCode.Failure, result)
                assertEquals(0, held.closed.get(), "sink closed while the write was still blocked")
            }
            held.release.countDown()
            assertTrue(held.closeCompleted.await(TIMEOUT_SECONDS, TimeUnit.SECONDS), "sink was not closed after the write finished")
        } finally {
            held.release.countDown()
        }
    }

    @Test
    fun testCancellingShutdownClosesSinkAfterBlockedWriteFinishes() {
        for (exporter in listOf(spanExporterFactory, logExporterFactory)) {
            val held = HeldSink()
            val (export, shutdown) = exporter(held)
            try {
                runBlocking {
                    export()
                    assertTrue(held.entered.await(TIMEOUT_SECONDS, TimeUnit.SECONDS))

                    val job = launch { shutdown() }
                    // Let shutdown start waiting for the blocked write before cancelling it.
                    delay(HELD_SINK_WAIT_MS)
                    withTimeout(LIFECYCLE_WAIT_MS) { job.cancelAndJoin() }

                    assertTrue(job.isCancelled)
                    assertEquals(0, held.closed.get(), "sink closed while the write was still blocked")
                }
                held.release.countDown()
                assertTrue(
                    held.closeCompleted.await(TIMEOUT_SECONDS, TimeUnit.SECONDS),
                    "sink was not closed after the cancelled shutdown's write finished",
                )
            } finally {
                held.release.countDown()
                runBlocking { shutdown() }
            }
        }
    }

    @Test
    fun testCancelledFlushDoesNotRetainIdleWaiters() {
        val held = HeldSink()
        // Long lifecycle timeout so each flush is still waiting when it gets cancelled.
        val exporter = OtlpFileExporter(
            sink = {
                held.entered.countDown()
                check(held.release.await(LIFECYCLE_WAIT_MS, TimeUnit.MILLISECONDS))
            },
            lifecycleTimeoutMs = LIFECYCLE_WAIT_MS,
        )
        val pool = Executors.newSingleThreadExecutor()
        try {
            pool.submit { exporter.exportTelemetry(listOf("{}")) }
            assertTrue(held.entered.await(TIMEOUT_SECONDS, TimeUnit.SECONDS))

            repeat(CANCELLED_FLUSH_COUNT) {
                runBlocking {
                    val job = launch { exporter.flush() }
                    delay(HELD_SINK_WAIT_MS)
                    withTimeout(LIFECYCLE_WAIT_MS) { job.cancelAndJoin() }
                    assertTrue(job.isCancelled)
                }
                assertEquals(0, idleWaiterCount(exporter), "a cancelled flush left its waiter registered")
            }
        } finally {
            held.release.countDown()
            pool.shutdownNow()
        }
    }

    @Test
    @Suppress("InjectDispatcher")
    fun testUnconfinedFlushDoesNotDeadlockWhenTheWriterFinishes() {
        repeat(UNCONFINED_ITERATIONS) {
            val held = HeldSink()
            // Long lifecycle timeout so the flush is still waiting when the write finishes.
            val exporter = OtlpFileExporter(
                sink = {
                    held.entered.countDown()
                    check(held.release.await(LIFECYCLE_WAIT_MS, TimeUnit.MILLISECONDS))
                },
                lifecycleTimeoutMs = LIFECYCLE_WAIT_MS,
            )
            val pool = Executors.newCachedThreadPool()
            try {
                val export = pool.submit { exporter.exportTelemetry(listOf("{}")) }
                assertTrue(held.entered.await(TIMEOUT_SECONDS, TimeUnit.SECONDS))

                // UNDISPATCHED runs the flush inline until it suspends waiting for the writer,
                // so completing its waiter resumes it on the thread that finishes the write.
                val flush = CoroutineScope(Dispatchers.Unconfined).async(start = CoroutineStart.UNDISPATCHED) {
                    exporter.flush()
                }
                // Keep other exports contending for the locks while the blocked write finishes.
                val contenders = (1..WORKER_COUNT).map {
                    pool.submit {
                        repeat(CONTENDER_EXPORTS) { exporter.exportTelemetry(listOf("{}")) }
                    }
                }
                held.release.countDown()

                export.get(TIMEOUT_SECONDS, TimeUnit.SECONDS)
                contenders.forEach { it.get(TIMEOUT_SECONDS, TimeUnit.SECONDS) }
                runBlocking { withTimeout(LIFECYCLE_WAIT_MS) { flush.await() } }
            } finally {
                held.release.countDown()
                pool.shutdownNow()
            }
        }
    }

    @Test
    fun testForceFlushDoesNotHangOnBlockedFlushSink() {
        val held = HeldFlushSink()
        val exporter = spanExporter(held.exporter())
        try {
            runBlocking {
                val started = System.nanoTime()
                val result = withTimeout(LIFECYCLE_WAIT_MS) { exporter.forceFlush() }
                val elapsedMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - started)
                assertTrue(awaitLatch(held.entered), "flush did not reach the sink")
                assertEquals(OperationResultCode.Failure, result)
                assertTrue(elapsedMs < HELD_SINK_RELEASE_WAIT_MS / 2, "forceFlush waited for the blocked flush to finish")
                assertEquals(1L, held.release.count, "forceFlush only returned after the blocked flush was released")
            }
        } finally {
            held.release.countDown()
            runBlocking { exporter.shutdown() }
        }
    }

    @Test
    fun testCancellingForceFlushReturnsPromptlyWhenFlushSinkIsBlocked() {
        val held = HeldFlushSink()
        val exporter = logExporter(held.exporter())
        try {
            runBlocking {
                val job = launch { exporter.forceFlush() }
                assertTrue(awaitLatch(held.entered), "flush did not reach the sink")

                withTimeout(LIFECYCLE_WAIT_MS) { job.cancelAndJoin() }

                assertTrue(job.isCancelled)
            }
        } finally {
            held.release.countDown()
            runBlocking { exporter.shutdown() }
        }
    }

    @Test
    fun testForceFlushWaitsForBlockedShutdownFlush() {
        for (logs in listOf(false, true)) {
            val held = HeldFlushSink()
            val fileExporter = held.exporter()
            val flush: suspend () -> OperationResultCode
            val shutdown: suspend () -> OperationResultCode
            if (logs) {
                val exporter = logExporter(fileExporter)
                flush = { exporter.forceFlush() }
                shutdown = { exporter.shutdown() }
            } else {
                val exporter = spanExporter(fileExporter)
                flush = { exporter.forceFlush() }
                shutdown = { exporter.shutdown() }
            }
            try {
                runBlocking {
                    val closing = launch { shutdown() }
                    assertTrue(awaitLatch(held.entered), "shutdown did not reach the final flush")

                    val started = System.nanoTime()
                    val blocked = withTimeout(LIFECYCLE_WAIT_MS) { flush() }
                    val elapsedMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - started)
                    assertEquals(OperationResultCode.Failure, blocked, "forceFlush succeeded while the shutdown flush was blocked")
                    assertTrue(elapsedMs >= SHORT_LIFECYCLE_TIMEOUT_MS / 2, "forceFlush did not wait for its deadline")
                    assertEquals(1L, held.release.count, "forceFlush only returned after the shutdown flush was released")

                    val waiting = launch { flush() }
                    delay(SHORT_LIFECYCLE_TIMEOUT_MS / 2)
                    assertTrue(waiting.isActive, "forceFlush finished while the shutdown flush was blocked")
                    withTimeout(LIFECYCLE_WAIT_MS) { waiting.cancelAndJoin() }
                    assertTrue(waiting.isCancelled)

                    held.release.countDown()
                    withTimeout(LIFECYCLE_WAIT_MS) { closing.join() }
                    assertEquals(OperationResultCode.Success, withTimeout(LIFECYCLE_WAIT_MS) { flush() })
                }
            } finally {
                held.release.countDown()
            }
        }
    }

    @Test
    fun testForceFlushReturnsFailureAfterShutdownFlushFailed() {
        for (logs in listOf(false, true)) {
            val fileExporter = OtlpFileExporter(
                flushSink = { error("flush boom") },
                lifecycleTimeoutMs = SHORT_LIFECYCLE_TIMEOUT_MS,
            )
            val flush: suspend () -> OperationResultCode
            val shutdown: suspend () -> OperationResultCode
            if (logs) {
                val exporter = logExporter(fileExporter)
                flush = { exporter.forceFlush() }
                shutdown = { exporter.shutdown() }
            } else {
                val exporter = spanExporter(fileExporter)
                flush = { exporter.forceFlush() }
                shutdown = { exporter.shutdown() }
            }
            runBlocking {
                assertEquals(OperationResultCode.Failure, withTimeout(LIFECYCLE_WAIT_MS) { shutdown() })
                assertEquals(
                    OperationResultCode.Failure,
                    withTimeout(LIFECYCLE_WAIT_MS) { flush() },
                    "forceFlush succeeded after the shutdown flush failed",
                )
            }
        }
    }

    @Test
    fun testFlushStartedBeforeCloseReportsTheCloseResult() {
        for (failClose in listOf(false, true)) {
            val dispatcher = ManualDispatcher()
            val fileExporter = OtlpFileExporter(
                flushSink = {},
                closeSink = {
                    if (failClose) {
                        error("close boom")
                    }
                },
                lifecycleTimeoutMs = LIFECYCLE_WAIT_MS,
                coroutineContext = dispatcher,
            )
            runBlocking {
                val flushing = async { fileExporter.flush() }
                assertTrue(dispatcher.awaitQueued(1), "flush job was not queued")
                val closing = async { fileExporter.close() }
                assertTrue(dispatcher.awaitQueued(2), "close job was not queued")

                // Run the flush job after close was requested but before the close job runs.
                dispatcher.runNext()
                delay(SHORT_LIFECYCLE_TIMEOUT_MS)
                assertTrue(flushing.isActive, "flush finished before the close ran")

                dispatcher.runNext()
                val expected = if (failClose) {
                    OperationResultCode.Failure
                } else {
                    OperationResultCode.Success
                }
                assertEquals(expected, withTimeout(LIFECYCLE_WAIT_MS) { flushing.await() })
                assertEquals(expected, withTimeout(LIFECYCLE_WAIT_MS) { closing.await() })
            }
        }
    }

    @Test
    fun testFlushCancelledBeforeStartReportsTheCloseResult() {
        for (failClose in listOf(false, true)) {
            val dispatcher = ManualDispatcher()
            val fileExporter = OtlpFileExporter(
                closeSink = {
                    if (failClose) {
                        error("close boom")
                    }
                },
                lifecycleTimeoutMs = LIFECYCLE_WAIT_MS,
                coroutineContext = dispatcher,
            )
            runBlocking {
                val flushing = async { fileExporter.flush() }
                assertTrue(dispatcher.awaitQueued(1), "flush job was not queued")
                val closing = async { fileExporter.close() }
                assertTrue(dispatcher.awaitQueued(2), "close job was not queued")

                // Finish the close first, which cancels the lifecycle scope before the flush job starts.
                dispatcher.runLast()
                val expected = if (failClose) {
                    OperationResultCode.Failure
                } else {
                    OperationResultCode.Success
                }
                assertEquals(expected, withTimeout(LIFECYCLE_WAIT_MS) { closing.await() })
                dispatcher.runAll()
                assertEquals(
                    expected,
                    withTimeout(LIFECYCLE_WAIT_MS) { flushing.await() },
                    "flush cancelled before start did not report the close result",
                )
            }
        }
    }

    @Test
    fun testShutdownDoesNotHangOnBlockedCloseSinkAndClosesItAfterwards() {
        for (makeExporter in listOf(spanFileExporterFactory, logFileExporterFactory)) {
            val held = HeldCloseSink()
            val handle: LifecycleHandle = makeExporter(held.exporter())
            val shutdown = handle.shutdown
            try {
                runBlocking {
                    val started = System.nanoTime()
                    val result = withTimeout(LIFECYCLE_WAIT_MS) { shutdown() }
                    val elapsedMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - started)
                    assertTrue(awaitLatch(held.entered), "close did not reach the sink")
                    assertEquals(OperationResultCode.Failure, result)
                    assertTrue(elapsedMs < HELD_SINK_RELEASE_WAIT_MS / 2, "shutdown waited for the blocked close to finish")
                    assertEquals(1L, held.release.count, "shutdown only returned after the blocked close was released")
                    assertEquals(0, held.closed.get(), "close reported done while the sink close was still blocked")
                }
                held.release.countDown()
                assertTrue(
                    held.closeCompleted.await(TIMEOUT_SECONDS, TimeUnit.SECONDS),
                    "sink was not closed after the blocked close was released",
                )
            } finally {
                held.release.countDown()
            }
        }
    }

    @Test
    fun testCancellingShutdownReturnsPromptlyWhenCloseSinkIsBlocked() {
        for (makeExporter in listOf(spanFileExporterFactory, logFileExporterFactory)) {
            val held = HeldCloseSink()
            val handle: LifecycleHandle = makeExporter(held.exporter())
            val shutdown = handle.shutdown
            try {
                runBlocking {
                    val job = launch { shutdown() }
                    assertTrue(awaitLatch(held.entered), "close did not reach the sink")

                    withTimeout(LIFECYCLE_WAIT_MS) { job.cancelAndJoin() }

                    assertTrue(job.isCancelled)
                    assertEquals(0, held.closed.get(), "close reported done while the sink close was still blocked")
                }
                held.release.countDown()
                assertTrue(
                    held.closeCompleted.await(TIMEOUT_SECONDS, TimeUnit.SECONDS),
                    "sink was not closed after the blocked close was released",
                )
            } finally {
                held.release.countDown()
            }
        }
    }
}

private class HeldSink {
    val entered = CountDownLatch(1)
    val release = CountDownLatch(1)
    val closeCompleted = CountDownLatch(1)
    val closed = AtomicInteger()

    fun exporter(): OtlpFileExporter = OtlpFileExporter(
        sink = {
            entered.countDown()
            check(release.await(LIFECYCLE_WAIT_MS, TimeUnit.MILLISECONDS))
        },
        closeSink = {
            closed.incrementAndGet()
            closeCompleted.countDown()
        },
        lifecycleTimeoutMs = SHORT_LIFECYCLE_TIMEOUT_MS,
    )
}

private class LifecycleHandle(
    val shutdown: suspend () -> OperationResultCode,
)

private data class ExporterHandle(
    val export: suspend () -> Unit,
    val shutdown: suspend () -> Unit,
)

private fun spanExporter(held: HeldSink): OtlpFileSpanExporter = OtlpFileSpanExporter(
    fileExporter = held.exporter(),
    initialDelayMs = 3,
    maxAttemptIntervalMs = 5,
    maxAttempts = 3,
    sdkErrorHandler = NoopSdkErrorHandler,
)

private fun logExporter(held: HeldSink): OtlpFileLogRecordExporter = OtlpFileLogRecordExporter(
    fileExporter = held.exporter(),
    initialDelayMs = 3,
    maxAttemptIntervalMs = 5,
    maxAttempts = 3,
    sdkErrorHandler = NoopSdkErrorHandler,
)

private val spanExporterFactory: (HeldSink) -> ExporterHandle = { held ->
    val exporter = spanExporter(held)
    ExporterHandle({ exporter.export(listOf(FakeSpanData())) }, { exporter.shutdown() })
}

private val logExporterFactory: (HeldSink) -> ExporterHandle = { held ->
    val exporter = logExporter(held)
    ExporterHandle({ exporter.export(listOf(FakeLogRecordData())) }, { exporter.shutdown() })
}

private fun fakeConfig(): ExportConfigDsl = object : ExportConfigDsl {
    override val clock: Clock = FakeClock()
    override val sdkErrorHandler = NoopSdkErrorHandler
}

private const val WORKER_COUNT = 4
private const val CANCELLED_FLUSH_COUNT = 5
private const val UNCONFINED_ITERATIONS = 50
private const val CONTENDER_EXPORTS = 20
private const val TIMEOUT_SECONDS = 10L
private const val HELD_SINK_WAIT_MS = 500L
private const val SHORT_LIFECYCLE_TIMEOUT_MS = 200L
private const val LIFECYCLE_WAIT_MS = 20_000L
private const val HELD_SINK_RELEASE_WAIT_MS = 60_000L
private const val LATCH_POLL_MS = 10L

/**
 * Runs [block] with stdout redirected and returns the captured lines, checking that the output
 * ends with a newline so every record is followed by exactly one.
 */
private inline fun captureStdout(block: () -> Unit): List<String> {
    val original = System.out
    val captured = ByteArrayOutputStream()
    try {
        System.setOut(PrintStream(captured, true, "UTF-8"))
        block()
    } finally {
        System.out.flush()
        System.setOut(original)
    }
    val contents = captured.toString("UTF-8")
    assertTrue(contents.endsWith("\n"), "stdout output should end with a newline")
    return contents.split("\n").dropLast(1)
}

private fun idleWaiterCount(exporter: OtlpFileExporter): Int {
    val field = OtlpFileExporter::class.java.getDeclaredField("idleWaiters")
    field.isAccessible = true
    return (field.get(exporter) as List<*>).size
}

private class HeldFlushSink {
    val entered = CountDownLatch(1)
    val release = CountDownLatch(1)

    fun exporter(): OtlpFileExporter = OtlpFileExporter(
        flushSink = {
            entered.countDown()
            check(release.await(HELD_SINK_RELEASE_WAIT_MS, TimeUnit.MILLISECONDS))
        },
        lifecycleTimeoutMs = SHORT_LIFECYCLE_TIMEOUT_MS,
    )
}

private class HeldCloseSink {
    val entered = CountDownLatch(1)
    val release = CountDownLatch(1)
    val closeCompleted = CountDownLatch(1)
    val closed = AtomicInteger()

    fun exporter(): OtlpFileExporter = OtlpFileExporter(
        closeSink = {
            entered.countDown()
            check(release.await(HELD_SINK_RELEASE_WAIT_MS, TimeUnit.MILLISECONDS))
            closed.incrementAndGet()
            closeCompleted.countDown()
        },
        lifecycleTimeoutMs = SHORT_LIFECYCLE_TIMEOUT_MS,
    )
}

private fun spanExporter(fileExporter: OtlpFileExporter): OtlpFileSpanExporter = OtlpFileSpanExporter(
    fileExporter = fileExporter,
    initialDelayMs = 3,
    maxAttemptIntervalMs = 5,
    maxAttempts = 3,
    sdkErrorHandler = NoopSdkErrorHandler,
)

private fun logExporter(fileExporter: OtlpFileExporter): OtlpFileLogRecordExporter = OtlpFileLogRecordExporter(
    fileExporter = fileExporter,
    initialDelayMs = 3,
    maxAttemptIntervalMs = 5,
    maxAttempts = 3,
    sdkErrorHandler = NoopSdkErrorHandler,
)

private val spanFileExporterFactory: (OtlpFileExporter) -> LifecycleHandle = { fileExporter ->
    val exporter = spanExporter(fileExporter)
    LifecycleHandle { exporter.shutdown() }
}

private val logFileExporterFactory: (OtlpFileExporter) -> LifecycleHandle = { fileExporter ->
    val exporter = logExporter(fileExporter)
    LifecycleHandle { exporter.shutdown() }
}

/**
 * Waits for [latch] off the runBlocking thread, so coroutines launched in the same runBlocking
 * can still start while the test waits.
 */
private suspend fun awaitLatch(latch: CountDownLatch): Boolean {
    val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(TIMEOUT_SECONDS)
    while (!latch.await(LATCH_POLL_MS, TimeUnit.MILLISECONDS)) {
        if (System.nanoTime() > deadline) {
            return false
        }
        delay(LATCH_POLL_MS)
    }
    return true
}

/**
 * Holds lifecycle jobs until the test runs them, so a flush job can be started before or after
 * the close job in a fixed order.
 */
private class ManualDispatcher : CoroutineDispatcher() {
    private val tasks = ConcurrentLinkedQueue<Runnable>()

    override fun dispatch(context: CoroutineContext, block: Runnable) {
        tasks.add(block)
    }

    fun runNext() {
        tasks.poll()?.run()
    }

    fun runLast() {
        val snapshot = tasks.toList()
        if (snapshot.isNotEmpty()) {
            val last = snapshot.last()
            tasks.remove(last)
            last.run()
        }
    }

    fun runAll() {
        while (true) {
            val next = tasks.poll() ?: return
            next.run()
        }
    }

    suspend fun awaitQueued(count: Int): Boolean {
        val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(TIMEOUT_SECONDS)
        while (tasks.size < count) {
            if (System.nanoTime() > deadline) {
                return false
            }
            delay(LATCH_POLL_MS)
        }
        return true
    }
}
