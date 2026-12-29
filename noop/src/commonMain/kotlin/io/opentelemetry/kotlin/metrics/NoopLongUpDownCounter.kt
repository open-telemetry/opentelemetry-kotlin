package io.opentelemetry.kotlin.metrics

import io.opentelemetry.kotlin.ExperimentalApi
import io.opentelemetry.kotlin.attributes.AttributesMutator
import io.opentelemetry.kotlin.context.Context

/**
 * No-op implementation of [LongUpDownCounter].
 */
@OptIn(ExperimentalApi::class)
internal object NoopLongUpDownCounter : LongUpDownCounter {
    override val name: String = ""
    override val unit: String? = null
    override val description: String? = null

    override fun enabled(): Boolean = false
    override fun add(value: Long, context: Context?, attributes: (AttributesMutator.() -> Unit)?) = Unit
}
