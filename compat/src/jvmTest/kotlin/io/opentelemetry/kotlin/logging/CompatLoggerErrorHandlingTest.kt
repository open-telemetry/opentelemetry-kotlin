package io.opentelemetry.kotlin.logging

import io.opentelemetry.kotlin.ExperimentalApi
import io.opentelemetry.kotlin.createCompatOpenTelemetry
import io.opentelemetry.kotlin.error.FakeSdkErrorHandler
import io.opentelemetry.kotlin.error.SdkErrorSeverity
import io.opentelemetry.kotlin.framework.SdkTracker
import io.opentelemetry.kotlin.logging.export.FakeLogRecordProcessor
import io.opentelemetry.kotlin.logging.export.compositeLogRecordProcessor
import io.opentelemetry.kotlin.logging.model.ReadWriteLogRecord
import io.opentelemetry.kotlin.semconv.ExceptionAttributes
import io.opentelemetry.kotlin.toOtelJavaApi
import io.opentelemetry.kotlin.tracing.SpanContext
import kotlinx.coroutines.runBlocking
import org.junit.Test
import kotlin.test.AfterTest
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalApi::class)
internal class CompatLoggerErrorHandlingTest {

    private val sdks = SdkTracker()

    private val errorHandler = FakeSdkErrorHandler()

    @AfterTest
    fun tearDown() = sdks.shutdownAll()

    @Test
    fun `throwing attributes lambda does not escape emit`() {
        val processor = FakeLogRecordProcessor()
        val logger = createLogger(processor)
        logger.emit(body = "log") { boom() }

        assertTrue(processor.logs.isEmpty())
        assertSingleError("Logger.emit failed")
    }

    @Test
    fun `throwing onEmit does not escape and other processors still run`() {
        val hostile = FakeLogRecordProcessor(action = { _, _ -> boom() })
        val healthy = FakeLogRecordProcessor()
        val logger = createLogger(hostile, healthy)
        logger.emit(body = "log")

        assertEquals(1, healthy.logs.size)
        assertSingleError("Export operation failed")
    }

    @Test
    fun `throwing scope attributes lambda does not escape getLogger`() {
        val processor = FakeLogRecordProcessor()
        val loggerProvider = createCompatOpenTelemetry {
            errorHandler(errorHandler)
            loggerProvider { export { processor } }
        }.also(sdks::track).loggerProvider
        loggerProvider.getLogger("test") { boom() }.emit(body = "log")

        assertTrue(processor.logs.isEmpty())
        assertSingleError("LoggerProvider.getLogger failed")
    }

    @Test
    fun `Java instrumentation recovers from logger configurator and config getter failures`() = runBlocking {
        val configurators = listOf(
            LoggerConfigurator { boom() },
            LoggerConfigurator { object : LoggerConfig { override val enabled: Boolean get() = boom() } },
            LoggerConfigurator { object : LoggerConfig { override val minimumSeverity: SeverityNumber get() = boom() } },
            LoggerConfigurator { object : LoggerConfig { override val traceBased: Boolean get() = boom() } },
        )
        for (configurator in configurators) {
            val handler = FakeSdkErrorHandler()
            val processor = FakeLogRecordProcessor()
            val sdk = createCompatOpenTelemetry {
                errorHandler(handler)
                loggerProvider {
                    loggerConfigurator { scope ->
                        if (scope.name == "failing") {
                            configurator.loggerConfig(scope)
                        } else {
                            object : LoggerConfig {}
                        }
                    }
                    export { processor }
                }
            }.also(sdks::track)
            val javaProvider = sdk.toOtelJavaApi().logsBridge
            javaProvider.get("failing").logRecordBuilder().setBody("dropped").emit()
            assertTrue(processor.logs.isEmpty())

            javaProvider.get("healthy").logRecordBuilder().setBody("kept").emit()
            assertEquals("kept", processor.logs.single().body)
            assertEquals(1, handler.errors.size)
            val error = handler.userCodeErrors.single()
            assertEquals("LoggerConfigurator.loggerConfig failed", error.message)
            assertEquals(SdkErrorSeverity.WARNING, error.severity)
            assertEquals("boom", error.cause.message)
            sdk.shutdown()
        }
    }

    @Test
    fun `unsupported log record writes are ignored and reported once per property`() {
        val processor = FakeLogRecordProcessor(action = { log, _ -> log.writeAllProperties() })
        val logger = createLogger(processor)
        logger.emit(body = "first", severityText = "INFO")
        logger.emit(body = "second", severityText = "INFO")

        val expected = listOf(
            "timestamp",
            "observedTimestamp",
            "severityNumber",
            "severityText",
            "body",
            "spanContext",
            "eventName",
        ).map { "ReadWriteLogRecord.$it" }
        assertEquals(expected.size, errorHandler.errors.size)
        assertEquals(expected, errorHandler.apiMisuses.map { it.api })
        errorHandler.errors.forEach { assertEquals(SdkErrorSeverity.WARNING, it.severity) }
        assertEquals(listOf("first", "second"), processor.logs.map { it.body })
        assertEquals("INFO", processor.logs.first().severityText)
    }

    @Test
    fun `log record attribute writes are applied and not reported`() {
        val processor = FakeLogRecordProcessor(action = { log, _ -> log.setStringAttribute("key", "value") })
        createLogger(processor).emit(body = "log")

        assertEquals("value", processor.logs.single().attributes["key"])
        assertTrue(errorHandler.errors.isEmpty())
    }

    @Test
    fun `compat logger user attributes win on key collisions`() {
        val processor = FakeLogRecordProcessor()
        val logger = createCompatOpenTelemetry {
            errorHandler(errorHandler)
            loggerProvider { export { processor } }
        }.also(sdks::track).loggerProvider.getLogger("test")

        logger.emit(
            body = "message",
            exception = RuntimeException("exception message"),
            attributes = {
                setStringAttribute(ExceptionAttributes.EXCEPTION_MESSAGE, "user message")
            }
        )

        assertEquals(1, processor.logs.size)
        val log = processor.logs.single()
        assertEquals("user message", log.attributes[ExceptionAttributes.EXCEPTION_MESSAGE])
    }

    @Suppress("SpreadOperator")
    private fun createLogger(vararg processors: FakeLogRecordProcessor): Logger =
        createCompatOpenTelemetry {
            errorHandler(errorHandler)
            loggerProvider {
                // Only the last export {} call is used, so several processors go through one composite.
                export { processors.singleOrNull() ?: compositeLogRecordProcessor(*processors) }
            }
        }.also(sdks::track).loggerProvider.getLogger("test")

    private fun assertSingleError(message: String) {
        assertEquals(1, errorHandler.errors.size)
        val error = errorHandler.userCodeErrors.single()
        assertEquals(message, error.message)
        assertEquals(SdkErrorSeverity.WARNING, error.severity)
        assertEquals("boom", error.cause.message)
    }

    private fun ReadWriteLogRecord.writeAllProperties() {
        timestamp = 1
        observedTimestamp = 2
        severityNumber = SeverityNumber.ERROR
        severityText = "ERROR"
        body = "changed"
        spanContext = SpanContext.create("0af7651916cd43dd8448eb211c80319c", "b7ad6b7169203331")
        eventName = "event"
    }

    private fun boom(): Nothing = error("boom")
}
