package io.opentelemetry.kotlin.init

import io.opentelemetry.kotlin.clock.FakeClock
import io.opentelemetry.kotlin.error.FakeSdkErrorHandler
import io.opentelemetry.kotlin.error.SdkError
import io.opentelemetry.kotlin.error.SdkErrorHandler
import io.opentelemetry.kotlin.error.SdkErrorSeverity
import io.opentelemetry.kotlin.tracing.export.FakeSpanProcessor
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull

internal class CompatErrorHandlerConfigTest {

    @Test
    fun `configured error handler receives reports`() {
        val handler = FakeSdkErrorHandler()
        val captured = captureExportErrorHandler {
            errorHandler(handler)
        }
        captured.onError(sdkError())
        assertEquals(1, handler.apiMisuses.size)
    }

    @Test
    fun `error handler configured after the export block still receives reports`() {
        val handler = FakeSdkErrorHandler()
        val captured = captureExportErrorHandler(configureHandlerFirst = false) {
            errorHandler(handler)
        }
        captured.onError(sdkError())
        assertEquals(1, handler.apiMisuses.size)
    }

    @Test
    fun `reports do not throw when no error handler is configured`() {
        val captured = captureExportErrorHandler { }
        captured.onError(sdkError())
    }

    @Test
    fun `a handler that throws does not terminate the process`() {
        val captured = captureExportErrorHandler {
            errorHandler { throw IllegalStateException("handler boom") }
        }
        captured.onError(sdkError())
    }

    /**
     * Builds a compat config and its tracer provider, capturing the [SdkErrorHandler] handed to the
     * `export` block. When [configureHandlerFirst] is false the handler is configured after that block
     * is declared.
     */
    private fun captureExportErrorHandler(
        configureHandlerFirst: Boolean = true,
        configure: CompatOpenTelemetryConfig.() -> Unit,
    ): SdkErrorHandler {
        var captured: SdkErrorHandler? = null
        val cfg = CompatOpenTelemetryConfig()
        if (configureHandlerFirst) {
            cfg.configure()
        }
        cfg.tracerProvider {
            export {
                captured = sdkErrorHandler
                FakeSpanProcessor()
            }
        }
        if (!configureHandlerFirst) {
            cfg.configure()
        }
        // The export block runs when the provider is built.
        CompatSdkConfigFactory(cfg, cfg.toBehavior(), FakeClock()).buildTracerProvider()
        return assertNotNull(captured)
    }

    private fun sdkError() = SdkError.ApiMisuse("TestApi", "boom", SdkErrorSeverity.WARNING)
}
