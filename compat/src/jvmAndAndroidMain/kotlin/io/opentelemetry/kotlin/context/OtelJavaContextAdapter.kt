package io.opentelemetry.kotlin.context

import io.opentelemetry.api.baggage.otelJavaBaggageContextKey
import io.opentelemetry.api.trace.otelJavaSpanContextKey
import io.opentelemetry.kotlin.ExperimentalApi
import io.opentelemetry.kotlin.aliases.OtelJavaBaggage
import io.opentelemetry.kotlin.aliases.OtelJavaContext
import io.opentelemetry.kotlin.aliases.OtelJavaContextKey
import io.opentelemetry.kotlin.aliases.OtelJavaScope
import io.opentelemetry.kotlin.aliases.OtelJavaSpan
import io.opentelemetry.kotlin.baggage.Baggage
import io.opentelemetry.kotlin.baggage.toOtelJavaBaggage
import io.opentelemetry.kotlin.baggage.toOtelKotlinBaggage
import io.opentelemetry.kotlin.tracing.Span
import io.opentelemetry.kotlin.tracing.SpanContext
import io.opentelemetry.kotlin.tracing.ext.asOtelJavaSpan
import io.opentelemetry.kotlin.tracing.model.OtelJavaSpanAdapter
import io.opentelemetry.kotlin.tracing.toOtelKotlinSpanContext
import java.util.WeakHashMap

/**
 * A Java view of a Kotlin [Context], so that `makeCurrent()` from Java reaches the installed Kotlin storage.
 *
 * Java's span and baggage keys map onto the Kotlin span and baggage. Any other Java key maps to a
 * Kotlin key that is created on first use and held for as long as the Java key is reachable.
 */
@OptIn(ExperimentalApi::class)
internal class OtelJavaContextAdapter(
    internal val impl: Context,
) : OtelJavaContext {

    @Suppress("UNCHECKED_CAST")
    override fun <V : Any?> get(key: OtelJavaContextKey<V>): V? {
        return when {
            key === otelJavaSpanContextKey -> getSpan() as V?
            key === otelJavaBaggageContextKey -> getBaggage() as V?
            else -> impl.get(key.toKotlinKey())
        }
    }

    override fun <V : Any> with(key: OtelJavaContextKey<V>, value: V?): OtelJavaContext {
        val ctx = when {
            key === otelJavaSpanContextKey -> Span.storeInContext(impl, (value as? OtelJavaSpan).toOtelKotlinSpan())
            key === otelJavaBaggageContextKey -> when (value) {
                is OtelJavaBaggage -> Baggage.storeInContext(impl, value.toOtelKotlinBaggage())
                else -> Baggage.clearFromContext(impl)
            }
            else -> impl.set(key.toKotlinKey(), value)
        }
        return OtelJavaContextAdapter(ctx)
    }

    override fun makeCurrent(): OtelJavaScope {
        val scope = impl.attach()
        return OtelJavaScope { scope.detach() }
    }

    private fun getSpan(): OtelJavaSpan? {
        val span = Span.fromContext(impl)
        if (!span.spanContext.isValid) {
            return null
        }
        return span.asOtelJavaSpan()
    }

    private fun getBaggage(): OtelJavaBaggage? {
        val baggage = Baggage.fromContext(impl)
        return when {
            baggage.asMap().isEmpty() -> null
            else -> baggage.toOtelJavaBaggage()
        }
    }

    private fun OtelJavaSpan?.toOtelKotlinSpan(): Span = when (this) {
        is OtelJavaSpanAdapter -> span
        null -> Span.nonRecording(SpanContext.invalid)
        else -> Span.nonRecording(spanContext.toOtelKotlinSpanContext())
    }

    override fun equals(other: Any?): Boolean = other is OtelJavaContextAdapter && other.impl == impl

    override fun hashCode(): Int = impl.hashCode()

    private companion object {
        // java context keys compare by identity, and the Kotlin keys don't reference them
        private val keys = WeakHashMap<OtelJavaContextKey<*>, ContextKey<*>>()

        @Suppress("UNCHECKED_CAST")
        fun <V> OtelJavaContextKey<V>.toKotlinKey(): ContextKey<V> = synchronized(keys) {
            keys.getOrPut(this) { ContextKey.create<V>(toString()) }
        } as ContextKey<V>
    }
}
