package io.opentelemetry.kotlin.config.envar.reader

import io.opentelemetry.kotlin.ExperimentalApi
import io.opentelemetry.kotlin.behavior.BatchProcessor
import io.opentelemetry.kotlin.config.envar.reader.EnvVarReadResult.Invalid
import io.opentelemetry.kotlin.config.envar.reader.EnvVarReadResult.Value

/**
 * Reads environment variables through [delegate], reports invalid values, and applies the fallback
 * required by each type.
 */
@OptIn(ExperimentalApi::class)
class ReportingEnvVarReader(
    private val delegate: EnvVarReader,
    private val onWarning: (EnvVarReadWarning) -> Unit,
) {

    internal fun warnIfBatchSizeCapped(processor: BatchProcessor, batchKey: String, queueKey: String) {
        val requested = processor.requestedQueueSize ?: return
        val effective = processor.maxExportBatchSize ?: return
        if (requested > effective) {
            onWarning(
                EnvVarReadWarning(batchKey, "Value $requested exceeds $queueKey ($effective); using $effective instead")
            )
        }
    }

    fun readString(name: String): String? =
        delegate.readString(name)
            .resolveNullable()

    fun readNonNegativeInt(name: String, acceptZero: Boolean = true): Int? =
        delegate.readNonNegativeInt(name)
            .flatMap { value ->
                if (acceptZero || value > 0) {
                    Value(value)
                } else {
                    Invalid(EnvVarReadWarning(name, "Zero is not allowed; ignoring"))
                }
            }
            .resolveNullable()

    fun readNonNegativeLong(name: String): Long? =
        delegate.readNonNegativeLong(name)
            .resolveNullable()

    fun readBoolean(name: String): Boolean =
        delegate.readBoolean(name)
            .resolveNullable()
            ?: false

    internal fun <T> readStringAndTransform(
        name: String,
        transform: (String) -> EnvVarReadResult<T?>,
    ): T? =
        delegate.readString(name)
            .flatMap(transform)
            .resolveNullable()

    /**
     * Reads a comma-separated list such as `otlp,console`. Items are trimmed and empty items are dropped
     * before [transform] runs. An empty list is passed on, so [transform] decides whether it is valid.
     */
    internal fun <T> readStringListAndTransform(
        name: String,
        transform: (List<String>) -> EnvVarReadResult<T?>,
    ): T? =
        readStringAndTransform(name) { value ->
            transform(value.split(',').map(String::trim).filter(String::isNotEmpty))
        }

    private fun <T> EnvVarReadResult<T>.resolveNullable(): T? =
        when (this) {
            is Value -> {
                this.warning?.let(onWarning)
                this.value
            }
            EnvVarReadResult.Unset -> {
                null
            }
            is Invalid -> {
                onWarning(this.warning)
                null
            }
        }
}
