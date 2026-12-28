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
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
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
private const val TIMEOUT_SECONDS = 10L
private const val HELD_SINK_WAIT_MS = 500L
private const val SHORT_LIFECYCLE_TIMEOUT_MS = 200L
private const val LIFECYCLE_WAIT_MS = 20_000L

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
