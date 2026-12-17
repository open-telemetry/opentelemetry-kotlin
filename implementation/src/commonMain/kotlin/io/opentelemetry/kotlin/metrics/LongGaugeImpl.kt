package io.opentelemetry.kotlin.metrics

import io.opentelemetry.kotlin.attributes.AttributesMutator
import io.opentelemetry.kotlin.context.Context

internal class LongGaugeImpl(
    override val name: String,
    override val unit: String?,
    override val description: String?,
) : LongGauge {
    override fun enabled(): Boolean = true
    override fun record(value: Long, context: Context?, attributes: (AttributesMutator.() -> Unit)?) = Unit
}
