package io.opentelemetry.kotlin.config.yaml.logging

import io.opentelemetry.kotlin.ExperimentalApi
import io.opentelemetry.kotlin.behavior.logging.LoggerProviderBehavior
import io.opentelemetry.kotlin.config.schema.model.LoggerProvider
import io.opentelemetry.kotlin.error.NoopSdkErrorHandler
import io.opentelemetry.kotlin.error.SdkErrorHandler

/**
 * Maps `logger_provider` onto its behavior.
 */
@OptIn(ExperimentalApi::class)
fun LoggerProvider.toBehavior(sdkErrorHandler: SdkErrorHandler = NoopSdkErrorHandler): LoggerProviderBehavior {
    val limits = limits?.toBehavior(sdkErrorHandler)
    val processors = processors.toBehavior(sdkErrorHandler)
    return LoggerProviderBehavior(
        logRecordLimits = limits,
        processors = processors,
    )
}
