package io.opentelemetry.kotlin.init

import io.opentelemetry.kotlin.ExperimentalApi
import io.opentelemetry.kotlin.ImplementationRestricted

/**
 * Defines configuration for the [io.opentelemetry.kotlin.metrics.MeterProvider].
 */
@SubclassOptInRequired(ImplementationRestricted::class)
@ExperimentalApi
@ConfigDsl
public interface MeterProviderConfigDsl : ResourceConfigDsl
