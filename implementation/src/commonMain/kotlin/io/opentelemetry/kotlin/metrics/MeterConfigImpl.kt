package io.opentelemetry.kotlin.metrics

/**
 * Internal implementation of [MeterConfig].
 */
internal class MeterConfigImpl(override val enabled: Boolean) : MeterConfig
