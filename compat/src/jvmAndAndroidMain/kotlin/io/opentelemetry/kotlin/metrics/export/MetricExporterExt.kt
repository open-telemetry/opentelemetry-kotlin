package io.opentelemetry.kotlin.metrics.export

import io.opentelemetry.kotlin.aliases.OtelJavaAggregation
import io.opentelemetry.kotlin.aliases.OtelJavaAggregationTemporality
import io.opentelemetry.kotlin.aliases.OtelJavaInstrumentType
import io.opentelemetry.kotlin.metrics.data.AggregationTemporality
import io.opentelemetry.kotlin.metrics.instrument.InstrumentKind

internal fun OtelJavaInstrumentType.toOtelKotlinInstrumentKind(): InstrumentKind = when (this) {
    OtelJavaInstrumentType.COUNTER -> InstrumentKind.COUNTER
    OtelJavaInstrumentType.UP_DOWN_COUNTER -> InstrumentKind.UP_DOWN_COUNTER
    OtelJavaInstrumentType.HISTOGRAM -> InstrumentKind.HISTOGRAM
    OtelJavaInstrumentType.GAUGE -> InstrumentKind.GAUGE
    OtelJavaInstrumentType.OBSERVABLE_COUNTER -> InstrumentKind.OBSERVABLE_COUNTER
    OtelJavaInstrumentType.OBSERVABLE_UP_DOWN_COUNTER -> InstrumentKind.OBSERVABLE_UP_DOWN_COUNTER
    OtelJavaInstrumentType.OBSERVABLE_GAUGE -> InstrumentKind.OBSERVABLE_GAUGE
}

internal fun AggregationTemporality.toOtelJavaAggregationTemporality(): OtelJavaAggregationTemporality = when (this) {
    AggregationTemporality.DELTA -> OtelJavaAggregationTemporality.DELTA
    AggregationTemporality.CUMULATIVE -> OtelJavaAggregationTemporality.CUMULATIVE
}

internal fun DefaultAggregation.toOtelJavaAggregation(): OtelJavaAggregation = when (this) {
    DefaultAggregation.DEFAULT -> OtelJavaAggregation.defaultAggregation()
    DefaultAggregation.DROP -> OtelJavaAggregation.drop()
    DefaultAggregation.SUM -> OtelJavaAggregation.sum()
    DefaultAggregation.LAST_VALUE -> OtelJavaAggregation.lastValue()
    DefaultAggregation.EXPLICIT_BUCKET_HISTOGRAM -> OtelJavaAggregation.explicitBucketHistogram()
    DefaultAggregation.BASE2_EXPONENTIAL_BUCKET_HISTOGRAM -> OtelJavaAggregation.base2ExponentialBucketHistogram()
}
