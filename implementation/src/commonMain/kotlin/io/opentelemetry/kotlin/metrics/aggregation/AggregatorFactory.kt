package io.opentelemetry.kotlin.metrics.aggregation

import io.opentelemetry.kotlin.metrics.instrument.InstrumentValueType

/** Creates the aggregator that matches this aggregation and value type. */
internal fun Aggregation.newAggregator(
    valueType: InstrumentValueType,
    recordSum: Boolean,
): Aggregator = when (this) {
    Aggregation.Drop -> DropAggregator
    Aggregation.Sum -> if (valueType == InstrumentValueType.LONG) {
        LongSumAggregator()
    } else {
        DoubleSumAggregator()
    }
    Aggregation.LastValue -> if (valueType == InstrumentValueType.LONG) {
        LongLastValueAggregator()
    } else {
        DoubleLastValueAggregator()
    }
    is Aggregation.ExplicitBucketHistogram -> ExplicitHistogramAggregator(
        boundaries = boundaries,
        recordMinMax = recordMinMax,
        recordSum = recordSum,
    )
    is Aggregation.Base2ExponentialBucketHistogram -> ExponentialHistogramAggregator(
        maxSize = maxSize,
        maxScale = maxScale,
        recordMinMax = recordMinMax,
        recordSum = recordSum,
    )
}
