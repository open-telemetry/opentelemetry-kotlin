package io.opentelemetry.kotlin.metrics

import io.opentelemetry.kotlin.aliases.OtelJavaAttributes
import io.opentelemetry.kotlin.aliases.OtelJavaContext
import io.opentelemetry.kotlin.aliases.OtelJavaLongUpDownCounter
import io.opentelemetry.kotlin.attributes.setOtelJavaAttributes
import io.opentelemetry.kotlin.context.toOtelKotlinContext

internal class OtelJavaLongUpDownCounterAdapter(
    private val impl: LongUpDownCounter,
) : OtelJavaLongUpDownCounter {
    override fun isEnabled(): Boolean = impl.enabled()

    override fun add(value: Long) {
        impl.add(value)
    }

    override fun add(value: Long, attributes: OtelJavaAttributes) {
        if (attributes.isEmpty) {
            impl.add(value)
        } else {
            impl.add(value) { setOtelJavaAttributes(attributes) }
        }
    }

    override fun add(value: Long, attributes: OtelJavaAttributes, context: OtelJavaContext) {
        val kotlinContext = context.toOtelKotlinContext()
        if (attributes.isEmpty) {
            impl.add(value, kotlinContext)
        } else {
            impl.add(value, kotlinContext) { setOtelJavaAttributes(attributes) }
        }
    }
}
