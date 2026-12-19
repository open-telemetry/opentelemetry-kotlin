package io.opentelemetry.kotlin.config.yaml.metrics

import io.opentelemetry.kotlin.ExperimentalApi
import io.opentelemetry.kotlin.behavior.metrics.MetricReaderBehavior
import io.opentelemetry.kotlin.behavior.metrics.PeriodicMetricReaderBehavior
import io.opentelemetry.kotlin.config.schema.model.MetricReader
import io.opentelemetry.kotlin.config.schema.model.PeriodicMetricReader
import io.opentelemetry.kotlin.config.yaml.nonNegativeOrWarn
import io.opentelemetry.kotlin.config.yaml.positiveIntOrWarn
import io.opentelemetry.kotlin.config.yaml.reportUnsupported
import io.opentelemetry.kotlin.error.GuardedSdkErrorHandler
import io.opentelemetry.kotlin.error.NoopSdkErrorHandler
import io.opentelemetry.kotlin.error.SdkError
import io.opentelemetry.kotlin.error.SdkErrorHandler
import io.opentelemetry.kotlin.error.SdkErrorSeverity

/**
 * Maps `meter_provider.readers` onto reader behaviors. A reader must be either `periodic` or `pull`: an entry
 * with both is dropped and reported to [sdkErrorHandler], and an entry with neither is skipped. `pull` readers
 * cannot be built from a config file yet, so they are dropped and reported. A periodic reader without a valid
 * `interval` gets the schema default of 60000 ms.
 */
@OptIn(ExperimentalApi::class)
fun List<MetricReader>.toBehavior(
    sdkErrorHandler: SdkErrorHandler = NoopSdkErrorHandler,
): List<MetricReaderBehavior> {
    val readers = mutableListOf<MetricReaderBehavior>()
    for (reader in this) {
        val periodic = reader.periodic
        val pull = reader.pull
        when {
            periodic != null && pull != null -> sdkErrorHandler.reportBothReaderTypes()
            periodic != null -> readers += MetricReaderBehavior(periodic = periodic.toBehavior(sdkErrorHandler))
            pull != null -> sdkErrorHandler.reportUnsupported(READERS_KEY, "pull")
        }
    }
    return readers
}

@OptIn(ExperimentalApi::class)
private fun PeriodicMetricReader.toBehavior(sdkErrorHandler: SdkErrorHandler): PeriodicMetricReaderBehavior =
    with(sdkErrorHandler) {
        PeriodicMetricReaderBehavior(
            // The schema sets 60000 when interval is omitted or null. Compat would otherwise use its own default.
            interval = nonNegativeOrWarn("$PERIODIC_KEY.interval", interval) ?: DEFAULT_INTERVAL_MS,
            timeout = nonNegativeOrWarn("$PERIODIC_KEY.timeout", timeout),
            maxExportBatchSize = positiveIntOrWarn(
                "$PERIODIC_KEY.max_export_batch_size/development",
                maxExportBatchSizeDevelopment,
            ),
            exporter = exporter.toBehavior(sdkErrorHandler),
        )
    }

/**
 * The report is guarded, so a throwing handler cannot stop the rest of the file from being mapped.
 */
@OptIn(ExperimentalApi::class)
private fun SdkErrorHandler.reportBothReaderTypes() {
    GuardedSdkErrorHandler(this).onError(
        SdkError.ApiMisuse(
            api = READERS_KEY,
            message = "A reader must be either periodic or pull, not both; ignoring reader",
            severity = SdkErrorSeverity.WARNING,
        )
    )
}

private const val DEFAULT_INTERVAL_MS = 60_000L
private const val READERS_KEY = "meter_provider.readers"
private const val PERIODIC_KEY = "$READERS_KEY.periodic"
