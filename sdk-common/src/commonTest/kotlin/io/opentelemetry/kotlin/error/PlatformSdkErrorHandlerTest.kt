package io.opentelemetry.kotlin.error

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

internal class PlatformSdkErrorHandlerTest {

    private val exc = IllegalStateException("boom")

    @Test
    fun formatsLogMessages() {
        val misuse = SdkError.ApiMisuse("Tracer.foo", "bad", SdkErrorSeverity.WARNING)
        assertEquals("Tracer.foo misused: bad", misuse.toLogMessage())
        val userCode = SdkError.UserCodeError(exc, "export", SdkErrorSeverity.ERROR)
        assertEquals("User code failed: export", userCode.toLogMessage())
        val sdkCode = SdkError.SdkCodeError(exc, "read", SdkErrorSeverity.ERROR)
        assertEquals("SDK code failed: read", sdkCode.toLogMessage())
    }

    @Test
    fun mapsEachSeverityToSameNamedLogLevel() {
        SdkErrorSeverity.entries.forEach { severity ->
            assertEquals(severity.name, severity.toPlatformLogLevel().name)
        }
    }

    @Test
    fun logsWithoutThrowing() {
        PlatformSdkErrorHandler.onError(SdkError.UserCodeError(exc, "export", SdkErrorSeverity.WARNING))
        PlatformSdkErrorHandler.onError(SdkError.SdkCodeError(exc, "export", SdkErrorSeverity.ERROR))
        PlatformSdkErrorHandler.onError(SdkError.ApiMisuse("Tracer.foo", "bad", SdkErrorSeverity.INFO))
    }

    @Test
    fun limitsRepeatedDefaultLogMessages() {
        val limiter = DefaultErrorLogLimiter()
        val messages = mutableListOf<String>()
        val error = SdkError.ApiMisuse("Tracer.foo", "bad", SdkErrorSeverity.WARNING)
        repeat(6) {
            logLimitedError(error, limiter) { message, _ -> messages += message }
        }

        assertEquals(4, messages.size)
        assertEquals("Tracer.foo misused: bad", messages.first())
        assertTrue(messages[1].contains("repeated 1"))
        assertTrue(messages[2].contains("repeated 2"))
        assertTrue(messages[3].contains("repeated 4"))
    }

    @Test
    fun preservesSafeCauseLoggingForFirstOccurrence() {
        val limiter = DefaultErrorLogLimiter()
        val messages = mutableListOf<String>()
        val error = SdkError.UserCodeError(exc, "export", SdkErrorSeverity.WARNING)
        logLimitedError(error, limiter) { message, _ ->
            messages += message
            if (messages.size == 1) {
                kotlin.error("logger failed")
            }
        }

        assertEquals(2, messages.size)
        assertTrue(messages.first().startsWith("User code failed: export\n"))
        assertEquals("User code failed: export", messages.last())
    }

    @Test
    fun summarizesOverflowAtWarningLevel() {
        val limiter = DefaultErrorLogLimiter(maxKeys = 1)
        val messages = mutableListOf<String>()
        val levels = mutableListOf<io.opentelemetry.kotlin.PlatformLogLevel>()
        val logger = { message: String, level: io.opentelemetry.kotlin.PlatformLogLevel ->
            messages += message
            levels += level
        }
        logLimitedError(SdkError.ApiMisuse("Tracer", "bad", SdkErrorSeverity.INFO), limiter, logger)
        val overflow = SdkError.ApiMisuse("Meter", "bad", SdkErrorSeverity.ERROR)
        repeat(3) { logLimitedError(overflow, limiter, logger) }

        assertEquals(3, messages.size)
        assertTrue(messages[1].contains("1 additional errors suppressed"))
        assertTrue(messages[2].contains("2 additional errors suppressed"))
        assertEquals(listOf("INFO", "WARNING", "WARNING"), levels.map { it.name })
    }

    @Test
    fun retriesWithoutCauseWhenLoggingFails() {
        verifyRetry("export failed", exc)
    }

    private fun verifyRetry(message: String, cause: Throwable) {
        val messages = mutableListOf<String>()
        var attempts = 0
        io.opentelemetry.kotlin.error.safelyPlatformLog(
            message,
            io.opentelemetry.kotlin.PlatformLogLevel.WARNING,
            cause,
        ) { loggedMessage, _ ->
            messages += loggedMessage
            if (attempts++ == 0) {
                kotlin.error("logger failed")
            }
        }

        assertEquals(2, messages.size)
        assertTrue(messages.first().startsWith("$message\n"))
        assertEquals(message, messages.last())
    }

    @Test
    fun swallowsFailureWhenRetryAlsoFails() {
        var attempts = 0

        io.opentelemetry.kotlin.error.safelyPlatformLog(
            "export failed",
            io.opentelemetry.kotlin.PlatformLogLevel.ERROR,
            exc,
        ) { _, _ ->
            attempts++
            error("logger failed")
        }

        assertEquals(2, attempts)
    }

    @Test
    fun doesNotRetryWithoutCause() {
        var attempts = 0

        io.opentelemetry.kotlin.error.safelyPlatformLog(
            "bad API use",
            io.opentelemetry.kotlin.PlatformLogLevel.WARNING,
            logger = { _, _ ->
                attempts++
                kotlin.error("logger failed")
            },
        )

        assertEquals(1, attempts)
    }
}
