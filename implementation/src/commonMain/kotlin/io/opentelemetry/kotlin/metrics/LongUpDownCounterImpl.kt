package io.opentelemetry.kotlin.metrics

import io.opentelemetry.kotlin.attributes.AttributesMutator
import io.opentelemetry.kotlin.context.Context

internal class LongUpDownCounterImpl(
    override val name: String,
    override val unit: String?,
    override val description: String?,
) : LongUpDownCounter {
    override fun enabled(): Boolean = true
    override fun add(value: Long, context: Context?, attributes: (AttributesMutator.() -> Unit)?) = Unit
}
