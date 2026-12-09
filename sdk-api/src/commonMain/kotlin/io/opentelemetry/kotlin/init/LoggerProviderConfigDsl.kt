package io.opentelemetry.kotlin.init

import io.opentelemetry.kotlin.ExperimentalApi
import io.opentelemetry.kotlin.logging.LoggerConfigurator
import io.opentelemetry.kotlin.logging.export.LogRecordProcessor

/**
 * Defines configuration for the [io.opentelemetry.kotlin.logging.LoggerProvider].
 */
@ExperimentalApi
@ConfigDsl
public interface LoggerProviderConfigDsl : ResourceConfigDsl {

    /**
     * The log record limits configuration for this logger provider.
     */
    public fun logRecordLimits(action: LogRecordLimitsConfigDsl.() -> Unit)

    /**
     * Configures how log records should be processed and exported. Each call adds a processor, and processors are
     * invoked in the order in which they were added.
     */
    public fun export(action: ExportConfigDsl.() -> LogRecordProcessor)

    /**
     * Configures behavior of the logger.
     */
    public fun loggerConfigurator(configurator: LoggerConfigurator)
}
