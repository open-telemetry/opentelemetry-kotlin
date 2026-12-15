package io.opentelemetry.kotlin.metrics.data

import io.opentelemetry.kotlin.ExperimentalApi
import io.opentelemetry.kotlin.ThreadSafe

/**
 * An exemplar of an integer measurement.
 */
@ExperimentalApi
@ThreadSafe
public interface LongExemplarData : ExemplarData {

    /** Original measurement value. */
    public val value: Long
}
