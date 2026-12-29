package io.opentelemetry.kotlin.behavior.logging

import io.opentelemetry.kotlin.ExperimentalApi
import io.opentelemetry.kotlin.behavior.Behavior
import io.opentelemetry.kotlin.behavior.mergeList
import io.opentelemetry.kotlin.behavior.mergeNode

/**
 * Behavior of logging.
 *
 * https://opentelemetry.io/docs/specs/otel/logs/sdk/#loggerprovider
 */
@OptIn(ExperimentalApi::class)
data class LoggerProviderBehavior(

    /**
     * Limits on log record data capture.
     */
    val logRecordLimits: LogRecordLimitsBehavior? = null,

    /**
     * Processors used by the logger provider.
     */
    val processors: List<LogRecordProcessorBehavior> = emptyList(),

) : Behavior<LoggerProviderBehavior> {

    override fun mergeWith(higher: LoggerProviderBehavior): LoggerProviderBehavior = copy(
        logRecordLimits = mergeNode(logRecordLimits, higher.logRecordLimits),
        processors = mergeList(processors, higher.processors),
    )
}
