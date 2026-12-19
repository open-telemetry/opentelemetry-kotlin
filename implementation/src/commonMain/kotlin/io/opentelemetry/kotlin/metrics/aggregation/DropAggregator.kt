package io.opentelemetry.kotlin.metrics.aggregation

import io.opentelemetry.kotlin.attributes.AttributesModel
import io.opentelemetry.kotlin.metrics.data.PointData

internal data object DropAggregator : Aggregator {
    override fun recordLong(value: Long) = Unit

    override fun recordDouble(value: Double) = Unit

    override fun collect(
        attributes: AttributesModel,
        startEpochNanos: Long,
        epochNanos: Long,
    ): PointData? = null

    override fun reset() = Unit
}
