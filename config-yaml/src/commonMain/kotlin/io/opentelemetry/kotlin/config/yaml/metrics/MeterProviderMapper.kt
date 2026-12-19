package io.opentelemetry.kotlin.config.yaml.metrics

import io.opentelemetry.kotlin.ExperimentalApi
import io.opentelemetry.kotlin.behavior.metrics.MeterProviderBehavior
import io.opentelemetry.kotlin.config.schema.model.MeterProvider
import io.opentelemetry.kotlin.config.yaml.reportUnsupported
import io.opentelemetry.kotlin.error.NoopSdkErrorHandler
import io.opentelemetry.kotlin.error.SdkErrorHandler

/**
 * Maps the `meter_provider` section onto its behavior. `views` cannot be built from a config file yet,
 * so they are dropped and reported to [sdkErrorHandler].
 */
@OptIn(ExperimentalApi::class)
fun MeterProvider.toBehavior(sdkErrorHandler: SdkErrorHandler = NoopSdkErrorHandler): MeterProviderBehavior {
    if (!views.isNullOrEmpty()) {
        sdkErrorHandler.reportUnsupported("meter_provider", "views")
    }
    return MeterProviderBehavior(
        readers = readers.toBehavior(sdkErrorHandler),
        exemplarFilter = exemplarFilter?.toSdkExemplarFilter(),
    )
}
