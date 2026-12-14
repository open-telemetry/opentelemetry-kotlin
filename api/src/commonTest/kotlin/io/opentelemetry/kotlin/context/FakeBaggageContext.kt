package io.opentelemetry.kotlin.context

import io.opentelemetry.kotlin.ExperimentalApi
import io.opentelemetry.kotlin.tracing.Span
import io.opentelemetry.kotlin.tracing.SpanContext

/**
 * Minimal immutable [Context] that only supports storing values.
 */
@OptIn(ExperimentalApi::class)
internal class FakeBaggageContext(
    private val values: Map<ContextKey<*>, Any?> = emptyMap(),
) : Context {

    override fun <T> set(key: ContextKey<T>, value: T?): Context =
        FakeBaggageContext(values + (key to value))

    @Suppress("UNCHECKED_CAST")
    override fun <T> get(key: ContextKey<T>): T? = values[key] as T?

    override fun attach(): Scope = error("Not supported")

    override fun storeSpan(span: Span): Context = error("Not supported")

    override fun storeSpanContext(spanContext: SpanContext): Context = error("Not supported")

    override val span: Span
        get() = error("Not supported")
}
