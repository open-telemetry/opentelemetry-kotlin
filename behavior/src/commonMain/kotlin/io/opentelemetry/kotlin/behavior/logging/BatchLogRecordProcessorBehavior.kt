package io.opentelemetry.kotlin.behavior.logging

import io.opentelemetry.kotlin.ExperimentalApi
import io.opentelemetry.kotlin.behavior.BatchProcessor
import io.opentelemetry.kotlin.behavior.BatchProcessorDelegate
import io.opentelemetry.kotlin.behavior.Behavior
import io.opentelemetry.kotlin.behavior.mergeNode

/**
 * Batching settings for the logger provider's processor. The exporter is configured on
 * [LogRecordProcessorBehavior]. Each null field is unset and defers to a lower configuration
 * layer or the SDK default.
 *
 * https://opentelemetry.io/docs/specs/otel/logs/sdk/#batching-processor
 */
@OptIn(ExperimentalApi::class)
data class BatchLogRecordProcessorBehavior(
    val delegate: BatchProcessorDelegate<LogRecordExporterBehavior> = BatchProcessorDelegate(),
) : LogRecordProcessorBehavior, Behavior<BatchLogRecordProcessorBehavior>, BatchProcessor by delegate {

    constructor(
        scheduleDelay: Long? = null,
        exportTimeout: Long? = null,
        maxQueueSize: Int? = null,
        requestedQueueSize: Int? = null,
        exporter: LogRecordExporterBehavior? = null,
    ) : this(
        BatchProcessorDelegate(
            scheduleDelay,
            exportTimeout,
            maxQueueSize,
            requestedQueueSize,
            exporter
        )
    )

    override val exporter: LogRecordExporterBehavior?
        get() = delegate.exporter

    override fun mergeWith(higher: BatchLogRecordProcessorBehavior): BatchLogRecordProcessorBehavior = copy(
        delegate = BatchProcessorDelegate(
            scheduleDelay = higher.scheduleDelay ?: scheduleDelay,
            exportTimeout = higher.exportTimeout ?: exportTimeout,
            maxQueueSize = higher.maxQueueSize ?: maxQueueSize,
            requestedQueueSize = higher.requestedQueueSize ?: requestedQueueSize,
            exporter = mergeNode(exporter, higher.exporter)
        ),
    )
}
