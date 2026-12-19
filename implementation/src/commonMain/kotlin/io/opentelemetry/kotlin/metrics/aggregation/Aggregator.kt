package io.opentelemetry.kotlin.metrics.aggregation

import io.opentelemetry.kotlin.attributes.AttributesModel
import io.opentelemetry.kotlin.metrics.data.PointData

/**
 * Accumulates measurements for one attribute set and turns them into a metric point when the
 * stream is collected.
 *
 * Non-finite floating-point measurements (`NaN`, `+Infinity`, `-Infinity`) are ignored so they
 * cannot corrupt a sum, bucket count, or min/max. The specification permits SDK-specific handling
 * of numerical limits as long as the SDK does not destabilize the host:
 *
 * https://opentelemetry.io/docs/specs/otel/metrics/sdk/#numerical-limits-handling
 */
internal interface Aggregator {

    fun recordLong(value: Long)

    fun recordDouble(value: Double)

    /** Returns `null` when no measurement has been recorded. */
    fun collect(
        attributes: AttributesModel,
        startEpochNanos: Long,
        epochNanos: Long,
    ): PointData?

    /** Clears accumulated measurements while preserving configuration. */
    fun reset()
}
