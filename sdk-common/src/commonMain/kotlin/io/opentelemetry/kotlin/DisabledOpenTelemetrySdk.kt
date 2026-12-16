package io.opentelemetry.kotlin

import io.opentelemetry.kotlin.propagation.TextMapPropagator

/**
 * Returns the SDK to use when the SDK is disabled. Every signal is a no-op, but a configured
 * [propagator] is kept because disabling the SDK has no effect on propagators. Returns
 * [NoopOpenTelemetrySdk] when [propagator] is null.
 *
 * https://opentelemetry.io/docs/specs/otel/configuration/sdk-environment-variables/#general-sdk-configuration
 */
@OptIn(ExperimentalApi::class)
public fun disabledOpenTelemetrySdk(propagator: TextMapPropagator?): OpenTelemetrySdk = when (propagator) {
    null -> NoopOpenTelemetrySdk
    else -> DisabledOpenTelemetrySdk(propagator)
}

@OptIn(ExperimentalApi::class)
private class DisabledOpenTelemetrySdk(
    override val propagator: TextMapPropagator,
) : OpenTelemetrySdk by NoopOpenTelemetrySdk
