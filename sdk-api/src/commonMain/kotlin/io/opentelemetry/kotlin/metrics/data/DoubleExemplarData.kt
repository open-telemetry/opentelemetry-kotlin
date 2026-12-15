package io.opentelemetry.kotlin.metrics.data

import io.opentelemetry.kotlin.ExperimentalApi
import io.opentelemetry.kotlin.ThreadSafe

/**
 * An exemplar of a floating-point measurement.
 */
@ExperimentalApi
@ThreadSafe
public interface DoubleExemplarData : ExemplarData {

    /** Original measurement value. */
    public val value: Double
}
