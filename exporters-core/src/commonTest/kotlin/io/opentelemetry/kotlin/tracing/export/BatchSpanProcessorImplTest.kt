package io.opentelemetry.kotlin.tracing.export

import io.opentelemetry.kotlin.ExperimentalApi
import io.opentelemetry.kotlin.behavior.ConsoleExporterBehavior
import io.opentelemetry.kotlin.behavior.tracing.BatchSpanProcessorBehavior
import io.opentelemetry.kotlin.behavior.tracing.SpanExporterBehavior
import io.opentelemetry.kotlin.behavior.tracing.SpanProcessorBehavior
import io.opentelemetry.kotlin.error.FakeSdkErrorHandler
import io.opentelemetry.kotlin.export.BatchTelemetryDefaults
import io.opentelemetry.kotlin.export.OperationResultCode
import io.opentelemetry.kotlin.tracing.FakeReadWriteSpan
import io.opentelemetry.kotlin.tracing.FakeSpanContext
import io.opentelemetry.kotlin.tracing.FakeTraceFlags
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlin.coroutines.cancellation.CancellationException
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds

@OptIn(ExperimentalApi::class, ExperimentalCoroutinesApi::class)
internal class BatchSpanProcessorImplTest {

    private lateinit var exporter: FakeSpanExporter
    private lateinit var processor: BatchSpanProcessorImpl
    private val dispatcher = StandardTestDispatcher()
    private val events = mutableListOf<String>()
    private var shutdownResult: OperationResultCode = OperationResultCode.Success
    private var shutdownError: Throwable? = null
    private val errorHandler = FakeSdkErrorHandler()

    @BeforeTest
    fun setup() {
        exporter = FakeSpanExporter(
            exportReturnValue = { record("export ${it.size}") },
            forceFlushReturnValue = { record("flush") },
            shutdownReturnValue = {
                shutdownError?.let { throw it }
                record("shutdown", shutdownResult)
            },
        )
        processor = BatchSpanProcessorImpl(
            exporter = exporter,
            maxQueueSize = 100,
            scheduleDelay = 1.milliseconds,
            exportTimeout = 1000.milliseconds,
            maxExportBatchSize = 10,
            sdkErrorHandler = errorHandler,
            dispatcher = dispatcher,
        )
    }

    @Test
    fun testBehaviorField() {
        val processor = BatchSpanProcessorImpl(
            exporter = StdoutSpanExporter(sdkErrorHandler = errorHandler),
            maxQueueSize = 100,
            scheduleDelay = 1.milliseconds,
            exportTimeout = 1000.milliseconds,
            maxExportBatchSize = 10,
            sdkErrorHandler = errorHandler,
        )
        assertEquals(
            SpanProcessorBehavior(
                batch = BatchSpanProcessorBehavior(
                    scheduleDelay = 1,
                    exportTimeout = 1000,
                    maxQueueSize = 100,
                    requestedQueueSize = 10,
                    exporter = SpanExporterBehavior(console = ConsoleExporterBehavior()),
                )
            ),
            processor.behavior
        )
    }

    @Test
    fun testBehaviorFieldInvalidValuesFallbackToDefaults() {
        val processor = BatchSpanProcessorImpl(
            exporter = StdoutSpanExporter(sdkErrorHandler = errorHandler),
            maxQueueSize = -1,
            scheduleDelay = Duration.INFINITE,
            exportTimeout = (-1000).milliseconds,
            maxExportBatchSize = -10,
            sdkErrorHandler = errorHandler,
        )
        assertEquals(
            SpanProcessorBehavior(
                batch = BatchSpanProcessorBehavior(
                    scheduleDelay = Duration.INFINITE.inWholeMilliseconds,
                    exportTimeout = BatchTelemetryDefaults.EXPORT_TIMEOUT_MS,
                    maxQueueSize = BatchTelemetryDefaults.MAX_QUEUE_SIZE,
                    requestedQueueSize = BatchTelemetryDefaults.MAX_EXPORT_BATCH_SIZE,
                    exporter = SpanExporterBehavior(console = ConsoleExporterBehavior()),
                )
            ),
            processor.behavior
        )
    }

    @Test
    fun testBehaviorFieldTestPositiveExportTimeout() {
        val processor = BatchSpanProcessorImpl(
            exporter = StdoutSpanExporter(sdkErrorHandler = errorHandler),
            maxQueueSize = -1,
            scheduleDelay = Duration.INFINITE,
            exportTimeout = 5_000.milliseconds,
            maxExportBatchSize = -10,
            sdkErrorHandler = errorHandler,
        )
        assertEquals(
            5_000,
            processor.behavior.batch?.exportTimeout
        )
    }

    @Test
    fun testBehaviorFieldTestPositiveSubSecondExportTimeout() {
        val processor = BatchSpanProcessorImpl(
            exporter = StdoutSpanExporter(sdkErrorHandler = errorHandler),
            maxQueueSize = -1,
            scheduleDelay = Duration.INFINITE,
            exportTimeout = 0.5.milliseconds,
            maxExportBatchSize = -10,
            sdkErrorHandler = errorHandler,
        )
        assertEquals(
            1,
            processor.behavior.batch?.exportTimeout
        )
    }

    @Test
    fun testBehaviorFieldTestNegativeExportTimeout() {
        val processor = BatchSpanProcessorImpl(
            exporter = StdoutSpanExporter(sdkErrorHandler = errorHandler),
            maxQueueSize = -1,
            scheduleDelay = Duration.INFINITE,
            exportTimeout = (-5_000).milliseconds,
            maxExportBatchSize = -10,
            sdkErrorHandler = errorHandler,
        )
        assertEquals(
            BatchTelemetryDefaults.EXPORT_TIMEOUT_MS,
            processor.behavior.batch?.exportTimeout
        )
    }

    @Test
    fun testBehaviorFieldTestInfiniteExportTimeout() {
        val processor = BatchSpanProcessorImpl(
            exporter = StdoutSpanExporter(sdkErrorHandler = errorHandler),
            maxQueueSize = -1,
            scheduleDelay = Duration.INFINITE,
            exportTimeout = Duration.INFINITE,
            maxExportBatchSize = -10,
            sdkErrorHandler = errorHandler,
        )
        assertEquals(
            0L,
            processor.behavior.batch?.exportTimeout
        )
    }

    @Test
    fun testOnlyOnEndIsRequired() = runTest(dispatcher) {
        assertFalse(processor.isStartRequired())
        assertTrue(processor.isEndRequired())
        assertFalse(processor.isOnEndingRequired())
        processor.shutdown()
        advanceUntilIdle()
    }

    @Test
    fun testOnEndNoOpAfterShutdown() = runTest(dispatcher) {
        processor.shutdown()
        advanceUntilIdle()

        val span = FakeReadWriteSpan()
        processor.onEnd(span)
        advanceUntilIdle()

        assertTrue(exporter.exports.isEmpty())
    }

    @Test
    fun testShutdownReturnsSuccessOnSecondCall() = runTest(dispatcher) {
        assertEquals(OperationResultCode.Success, processor.shutdown())
        assertEquals(OperationResultCode.Success, processor.shutdown())
    }

    @Test
    fun testForceFlushWorksAfterShutdown() = runTest(dispatcher) {
        processor.shutdown()
        advanceUntilIdle()
        assertEquals(OperationResultCode.Success, processor.forceFlush())
    }

    @Test
    fun testOnEndSkipsUnsampledSpan() = runTest(dispatcher) {
        val span = FakeReadWriteSpan(
            spanContext = FakeSpanContext(traceFlags = FakeTraceFlags(isSampled = false))
        )

        processor.onEnd(span)
        processor.forceFlush()
        processor.shutdown()
        advanceUntilIdle()

        assertTrue(exporter.exports.isEmpty())
    }

    @Test
    fun testForceFlushAndShutdownExportBeforeDelegating() = runTest(dispatcher) {
        shutdownResult = OperationResultCode.Failure
        processor.onEnd(FakeReadWriteSpan())
        assertEquals(OperationResultCode.Success, processor.forceFlush())
        processor.onEnd(FakeReadWriteSpan())
        assertEquals(OperationResultCode.Failure, processor.shutdown())
        assertEquals(listOf("export 1", "flush", "export 1", "flush", "shutdown"), events)
    }

    @Test
    fun testExporterShutdownThrowingIsReported() = runTest(dispatcher) {
        shutdownError = IllegalStateException("boom")
        assertEquals(OperationResultCode.Failure, processor.shutdown())
        assertEquals(1, errorHandler.userCodeErrors.size)
    }

    @Test
    fun testExporterShutdownCancellationDoesNotEscape() = runTest(dispatcher) {
        shutdownError = CancellationException("exporter cancelled")
        assertEquals(OperationResultCode.Failure, processor.shutdown())
        assertEquals(1, errorHandler.userCodeErrors.size)
    }

    private fun record(event: String, result: OperationResultCode = OperationResultCode.Success): OperationResultCode {
        events += event
        return result
    }
}
