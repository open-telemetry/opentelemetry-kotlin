package io.opentelemetry.kotlin.metrics.export

import io.opentelemetry.kotlin.aliases.OtelJavaAggregation
import io.opentelemetry.kotlin.aliases.OtelJavaAggregationTemporality
import io.opentelemetry.kotlin.aliases.OtelJavaInstrumentType
import io.opentelemetry.kotlin.metrics.data.AggregationTemporality
import io.opentelemetry.kotlin.metrics.instrument.InstrumentKind
import org.junit.Test
import kotlin.test.assertEquals

internal class MetricExporterExtTest {

    @Test
    fun toOtelKotlinInstrumentKind() {
        val expected = mapOf(
            OtelJavaInstrumentType.COUNTER to InstrumentKind.COUNTER,
            OtelJavaInstrumentType.UP_DOWN_COUNTER to InstrumentKind.UP_DOWN_COUNTER,
            OtelJavaInstrumentType.HISTOGRAM to InstrumentKind.HISTOGRAM,
            OtelJavaInstrumentType.GAUGE to InstrumentKind.GAUGE,
            OtelJavaInstrumentType.OBSERVABLE_COUNTER to InstrumentKind.OBSERVABLE_COUNTER,
            OtelJavaInstrumentType.OBSERVABLE_UP_DOWN_COUNTER to InstrumentKind.OBSERVABLE_UP_DOWN_COUNTER,
            OtelJavaInstrumentType.OBSERVABLE_GAUGE to InstrumentKind.OBSERVABLE_GAUGE,
        )
        expected.forEach { (source, target) ->
            assertEquals(target, source.toOtelKotlinInstrumentKind())
        }
    }

    @Test
    fun toOtelJavaAggregationTemporality() {
        val expected = mapOf(
            AggregationTemporality.DELTA to OtelJavaAggregationTemporality.DELTA,
            AggregationTemporality.CUMULATIVE to OtelJavaAggregationTemporality.CUMULATIVE,
        )
        expected.forEach { (source, target) ->
            assertEquals(target, source.toOtelJavaAggregationTemporality())
        }
    }

    @Test
    fun toOtelJavaAggregation() {
        val expected = mapOf(
            DefaultAggregation.DEFAULT to OtelJavaAggregation.defaultAggregation(),
            DefaultAggregation.DROP to OtelJavaAggregation.drop(),
            DefaultAggregation.SUM to OtelJavaAggregation.sum(),
            DefaultAggregation.LAST_VALUE to OtelJavaAggregation.lastValue(),
            DefaultAggregation.EXPLICIT_BUCKET_HISTOGRAM to OtelJavaAggregation.explicitBucketHistogram(),
            DefaultAggregation.BASE2_EXPONENTIAL_BUCKET_HISTOGRAM to OtelJavaAggregation.base2ExponentialBucketHistogram(),
        )
        expected.forEach { (source, target) ->
            assertEquals(target, source.toOtelJavaAggregation())
        }
    }
}
