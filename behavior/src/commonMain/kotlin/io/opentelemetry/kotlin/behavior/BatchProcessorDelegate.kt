package io.opentelemetry.kotlin.behavior

import io.opentelemetry.kotlin.ExperimentalApi

private const val DEFAULT_MAX_EXPORT_BATCH_SIZE = 512
private const val DEFAULT_MAX_QUEUE_SIZE = 2048

@ExperimentalApi
data class BatchProcessorDelegate<T : Exporter>(
    override val scheduleDelay: Long? = null,
    override val exportTimeout: Long? = null,
    override val maxQueueSize: Int? = null,
    override val requestedQueueSize: Int? = null,
    override val exporter: T? = null,
) : BatchProcessor {
    override val maxExportBatchSize: Int? = if (maxQueueSize == null && requestedQueueSize == null) {
        null
    } else {
        minOf(requestedQueueSize ?: DEFAULT_MAX_EXPORT_BATCH_SIZE, maxQueueSize ?: DEFAULT_MAX_QUEUE_SIZE)
    }
}
