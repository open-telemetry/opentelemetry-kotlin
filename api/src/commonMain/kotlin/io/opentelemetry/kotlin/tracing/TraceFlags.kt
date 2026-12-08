package io.opentelemetry.kotlin.tracing

import io.opentelemetry.kotlin.ImplementationRestricted
import io.opentelemetry.kotlin.ThreadSafe

/**
 * Contains details about the trace.
 *
 * https://opentelemetry.io/docs/specs/otel/trace/api/#spancontext
 */
@SubclassOptInRequired(ImplementationRestricted::class)
@ThreadSafe
public interface TraceFlags {

    /**
     * True if the trace is sampled.
     */
    public val isSampled: Boolean

    /**
     * True if the trace is random.
     */
    public val isRandom: Boolean
}
