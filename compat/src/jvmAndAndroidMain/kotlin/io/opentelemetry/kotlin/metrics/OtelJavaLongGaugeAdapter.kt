package io.opentelemetry.kotlin.metrics

import io.opentelemetry.kotlin.aliases.OtelJavaAttributes
import io.opentelemetry.kotlin.aliases.OtelJavaContext
import io.opentelemetry.kotlin.aliases.OtelJavaLongGauge
import io.opentelemetry.kotlin.attributes.setOtelJavaAttributes
import io.opentelemetry.kotlin.context.toOtelKotlinContext

internal class OtelJavaLongGaugeAdapter(
    private val impl: LongGauge,
) : OtelJavaLongGauge {
    override fun isEnabled(): Boolean = impl.enabled()

    override fun set(value: Long) {
        impl.record(value)
    }

    override fun set(value: Long, attributes: OtelJavaAttributes) {
        if (attributes.isEmpty) {
            impl.record(value)
        } else {
            impl.record(value) { setOtelJavaAttributes(attributes) }
        }
    }

    override fun set(value: Long, attributes: OtelJavaAttributes, context: OtelJavaContext) {
        val kotlinContext = context.toOtelKotlinContext()
        if (attributes.isEmpty) {
            impl.record(value, kotlinContext)
        } else {
            impl.record(value, kotlinContext) { setOtelJavaAttributes(attributes) }
        }
    }
}
