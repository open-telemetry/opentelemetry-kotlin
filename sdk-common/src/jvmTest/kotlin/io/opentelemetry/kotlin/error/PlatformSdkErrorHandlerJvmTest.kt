package io.opentelemetry.kotlin.error

import kotlin.test.Test
import kotlin.test.assertTrue

internal class PlatformSdkErrorHandlerJvmTest {

    @Test
    fun toleratesHostileThrowable() {
        PlatformSdkErrorHandler.onError(
            SdkError.UserCodeError(HostileThrowable(), "export", SdkErrorSeverity.WARNING),
        )
    }

    @Test
    fun preservesInterruptStatusWhenLoggerThrows() {
        Thread.interrupted()
        try {
            val limiter = DefaultErrorLogLimiter()
            val error = SdkError.ApiMisuse("Tracer", "bad", SdkErrorSeverity.WARNING)
            logLimitedError(error, limiter) { _, _ -> throw InterruptedException() }
            assertTrue(Thread.currentThread().isInterrupted)
        } finally {
            Thread.interrupted()
        }
    }

    @Suppress("ExceptionRaisedInUnexpectedLocation")
    private class HostileThrowable : Throwable() {
        override val message: String
            get() = throw AssertionError("message accessed")

        override fun getStackTrace(): Array<StackTraceElement> =
            throw AssertionError("stack trace accessed")

        override fun toString(): String = throw AssertionError("toString called")
    }
}
