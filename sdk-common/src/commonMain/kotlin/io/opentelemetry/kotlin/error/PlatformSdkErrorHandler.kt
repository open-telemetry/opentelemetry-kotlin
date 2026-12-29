package io.opentelemetry.kotlin.error

import io.opentelemetry.kotlin.PlatformLogLevel
import io.opentelemetry.kotlin.platformLog
import io.opentelemetry.kotlin.safeExceptionAttributes

/**
 * The default [SdkErrorHandler] logs the first occurrence of each error pattern in full
 * and summarizes repetitions to avoid flooding the host's platform log.
 * Custom error handlers still receive every error without rate limiting.
 */
public object PlatformSdkErrorHandler : SdkErrorHandler {
    private val limiter = DefaultErrorLogLimiter()
    private val logger = { message: String, level: PlatformLogLevel ->
        platformLog(message, level)
    }

    override fun onError(error: SdkError) {
        logLimitedError(error, limiter, logger)
    }
}

internal fun logLimitedError(
    error: SdkError,
    limiter: DefaultErrorLogLimiter,
    logger: (String, PlatformLogLevel) -> Unit,
) {
    try {
        when (val decision = limiter.record(error)) {
            DefaultErrorLogLimiter.Decision.Full -> {
                val level = error.severity.toPlatformLogLevel()
                when (error) {
                    is SdkError.ApiMisuse -> safelyPlatformLog(error.toLogMessage(), level, logger = logger)
                    is SdkError.UserCodeError -> safelyPlatformLog(error.toLogMessage(), level, error.cause, logger)
                    is SdkError.SdkCodeError -> safelyPlatformLog(error.toLogMessage(), level, error.cause, logger)
                }
            }
            DefaultErrorLogLimiter.Decision.Skip -> {
                return
            }
            is DefaultErrorLogLimiter.Decision.Repeated -> {
                safelyPlatformLog(
                    "${error.toLogMessage()} (repeated ${decision.count} times; subsequent occurrences suppressed)",
                    error.severity.toPlatformLogLevel(),
                    logger = logger,
                )
            }
            is DefaultErrorLogLimiter.Decision.Overflow -> {
                safelyPlatformLog(
                    "SDK error logger reached its pattern limit; ${decision.count} additional errors suppressed",
                    PlatformLogLevel.WARNING,
                    logger = logger,
                )
            }
        }
    } catch (ignored: Throwable) {
        ignored.restoreInterruptIfNeeded()
        // Logging should never disrupt the host application.
    }
}

internal fun safelyPlatformLog(
    message: String,
    level: PlatformLogLevel,
    cause: Throwable? = null,
    logger: (String, PlatformLogLevel) -> Unit,
) {
    val messageWithCause = cause?.let { safeExceptionAttributes(it).stacktrace }
        ?.let { "$message\n$it" }
        ?: message
    try {
        logger(messageWithCause, level)
    } catch (ignored: Throwable) {
        ignored.restoreInterruptIfNeeded()
        if (cause != null) {
            try {
                logger(message, level)
            } catch (ignored: Throwable) {
                ignored.restoreInterruptIfNeeded()
                // The default error handler must never destabilize the host application.
            }
        }
    }
}

internal fun SdkError.toLogMessage(): String = when (this) {
    is SdkError.ApiMisuse -> "$api misused: $message"
    is SdkError.UserCodeError -> "User code failed: $message"
    is SdkError.SdkCodeError -> "SDK code failed: $message"
}

internal fun SdkErrorSeverity.toPlatformLogLevel(): PlatformLogLevel = when (this) {
    SdkErrorSeverity.INFO -> PlatformLogLevel.INFO
    SdkErrorSeverity.WARNING -> PlatformLogLevel.WARNING
    SdkErrorSeverity.ERROR -> PlatformLogLevel.ERROR
}
