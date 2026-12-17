package io.opentelemetry.kotlin.logging

import io.opentelemetry.kotlin.ExperimentalApi
import io.opentelemetry.kotlin.InstrumentationScopeInfo
import io.opentelemetry.kotlin.context.Context
import io.opentelemetry.kotlin.createCompatOpenTelemetry
import io.opentelemetry.kotlin.error.FakeSdkErrorHandler
import io.opentelemetry.kotlin.export.OperationResultCode
import io.opentelemetry.kotlin.framework.SdkTracker
import io.opentelemetry.kotlin.logging.export.FakeLogRecordProcessor
import io.opentelemetry.kotlin.logging.export.LogRecordProcessor
import io.opentelemetry.kotlin.logging.model.ReadWriteLogRecord
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Verifies that `Logger.enabled()` in compat mode asks the Kotlin processor configured through
 * `export { }`, as the Kotlin SDK does.
 */
@OptIn(ExperimentalApi::class)
internal class CompatLoggerProcessorEnabledTest {

    private val sdks = SdkTracker()
    private val errorHandler = FakeSdkErrorHandler()

    @AfterTest
    fun tearDown() = sdks.shutdownAll()

    private fun logger(processor: LogRecordProcessor): Logger {
        val otel = createCompatOpenTelemetry {
            errorHandler(errorHandler)
            loggerProvider { export { processor } }
        }.also(sdks::track)
        return otel.loggerProvider.getLogger("test", version = "1.0")
    }

    @Test
    fun `enabled is false when the processor returns false`() {
        val logger = logger(FakeLogRecordProcessor(enabledResult = { false }))

        assertFalse(logger.enabled())
        assertFalse(logger.enabled(severityNumber = SeverityNumber.ERROR))
        assertFalse(logger.enabled(context = Context.root()))
        assertFalse(errorHandler.hasErrors())
    }

    @Test
    fun `enabled is true when the processor returns true`() {
        val logger = logger(FakeLogRecordProcessor(enabledResult = { true }))

        assertTrue(logger.enabled())
        assertFalse(errorHandler.hasErrors())
    }

    @Test
    fun `enabled is true and reported when the processor throws`() {
        val logger = logger(FakeLogRecordProcessor(enabledResult = { error("boom") }))

        assertTrue(logger.enabled())
        assertEquals(1, errorHandler.userCodeErrors.size)
        assertTrue(errorHandler.sdkCodeErrors.isEmpty())
    }

    @Test
    fun `processor receives the logger scope, severity, event name and context`() {
        val processor = RecordingEnabledProcessor()
        val logger = logger(processor)
        val context = Context.root()

        assertTrue(
            logger.enabled(
                context = context,
                severityNumber = SeverityNumber.WARN,
                eventName = "checkout.failed",
            )
        )

        val call = processor.calls.single()
        assertEquals(context, call.context)
        assertEquals("test", call.scope.name)
        assertEquals("1.0", call.scope.version)
        assertEquals(SeverityNumber.WARN, call.severityNumber)
        assertEquals("checkout.failed", call.eventName)
    }

    @Test
    fun `processor is not asked when the logger config disables the logger`() {
        val processor = RecordingEnabledProcessor()
        val otel = createCompatOpenTelemetry {
            errorHandler(errorHandler)
            loggerProvider {
                export { processor }
                loggerConfigurator {
                    object : LoggerConfig {
                        override val enabled = false
                    }
                }
            }
        }.also(sdks::track)

        assertFalse(otel.loggerProvider.getLogger("test").enabled())
        assertTrue(processor.calls.isEmpty())
    }

    private class EnabledCall(
        val context: Context,
        val scope: InstrumentationScopeInfo,
        val severityNumber: SeverityNumber?,
        val eventName: String?,
    )

    private class RecordingEnabledProcessor : LogRecordProcessor {
        val calls = mutableListOf<EnabledCall>()

        override fun onEmit(log: ReadWriteLogRecord, context: Context) = Unit

        override fun enabled(
            context: Context,
            instrumentationScopeInfo: InstrumentationScopeInfo,
            severityNumber: SeverityNumber?,
            eventName: String?,
        ): Boolean {
            calls += EnabledCall(context, instrumentationScopeInfo, severityNumber, eventName)
            return true
        }

        override suspend fun forceFlush(): OperationResultCode = OperationResultCode.Success
        override suspend fun shutdown(): OperationResultCode = OperationResultCode.Success
    }
}
