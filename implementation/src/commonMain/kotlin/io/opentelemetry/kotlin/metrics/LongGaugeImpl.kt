package io.opentelemetry.kotlin.metrics

import io.opentelemetry.kotlin.attributes.AttributesMutator
import io.opentelemetry.kotlin.context.Context
import io.opentelemetry.kotlin.metrics.instrument.InstrumentDescriptor
import io.opentelemetry.kotlin.metrics.instrument.SdkInstrument

internal class LongGaugeImpl(
    override val descriptor: InstrumentDescriptor,
    override val metricDescriptors: List<MetricDescriptor>,
) : LongGauge, SdkInstrument {
    override fun enabled(): Boolean = metricDescriptors.isNotEmpty()

    override fun record(value: Long, context: Context?, attributes: (AttributesMutator.() -> Unit)?) = Unit
}
