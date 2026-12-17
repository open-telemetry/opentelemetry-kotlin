package io.opentelemetry.kotlin.metrics

import io.opentelemetry.kotlin.ExperimentalApi
import io.opentelemetry.kotlin.ThreadSafe
import io.opentelemetry.kotlin.attributes.AttributesMutator
import io.opentelemetry.kotlin.context.Context

/**
 * A synchronous instrument for recording non-additive integer values.
 *
 * https://opentelemetry.io/docs/specs/otel/metrics/api/#gauge
 */
@ExperimentalApi
@ThreadSafe
public interface LongGauge : SynchronousInstrument {
    /**
     * Records the current [value], optionally associating a [context] and attributes with the
     * measurement.
     */
    public fun record(
        value: Long,
        context: Context? = null,
        attributes: (AttributesMutator.() -> Unit)? = null,
    )
}
