package io.opentelemetry.kotlin.metrics.data

import io.opentelemetry.kotlin.aliases.OtelJavaAggregationTemporality
import io.opentelemetry.kotlin.aliases.OtelJavaAttributeKey
import io.opentelemetry.kotlin.aliases.OtelJavaAttributes
import io.opentelemetry.kotlin.aliases.OtelJavaDoublePointData
import io.opentelemetry.kotlin.aliases.OtelJavaExponentialHistogramBuckets
import io.opentelemetry.kotlin.aliases.OtelJavaExponentialHistogramData
import io.opentelemetry.kotlin.aliases.OtelJavaExponentialHistogramPointData
import io.opentelemetry.kotlin.aliases.OtelJavaGaugeData
import io.opentelemetry.kotlin.aliases.OtelJavaHistogramData
import io.opentelemetry.kotlin.aliases.OtelJavaHistogramPointData
import io.opentelemetry.kotlin.aliases.OtelJavaImmutableMetricData
import io.opentelemetry.kotlin.aliases.OtelJavaInstrumentationScopeInfo
import io.opentelemetry.kotlin.aliases.OtelJavaLongPointData
import io.opentelemetry.kotlin.aliases.OtelJavaMetricData
import io.opentelemetry.kotlin.aliases.OtelJavaResource
import io.opentelemetry.kotlin.aliases.OtelJavaSumData
import io.opentelemetry.kotlin.aliases.OtelJavaSummaryData
import io.opentelemetry.kotlin.error.FakeSdkErrorHandler
import io.opentelemetry.kotlin.error.NoopSdkErrorHandler
import io.opentelemetry.kotlin.error.SdkErrorSeverity
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

internal class MetricDataAdapterTest {
    private val attributes = OtelJavaAttributes.of(OtelJavaAttributeKey.stringKey("key"), "value")
    private val resource = OtelJavaResource.create(attributes, "resource-schema")
    private val scope = OtelJavaInstrumentationScopeInfo.builder("scope")
        .setVersion("1.0").setSchemaUrl("scope-schema").setAttributes(attributes).build()
    private val longPoint = OtelJavaLongPointData.create(10, 20, attributes, Long.MAX_VALUE)
    private val doublePoint = OtelJavaDoublePointData.create(10, 20, attributes, 1.25, emptyList())

    @Test
    fun `gauges preserve numeric values`() {
        val longs = adapt(
            OtelJavaImmutableMetricData.createLongGauge(
                resource,
                scope,
                "metric",
                "description",
                "ms",
                OtelJavaGaugeData.createLongGaugeData(listOf(longPoint))
            )
        )
        assertEquals(Long.MAX_VALUE, assertIs<GaugeData.LongGaugeData>(longs.data).points.single().value)
        val doubles = adapt(
            OtelJavaImmutableMetricData.createDoubleGauge(
                resource,
                scope,
                "metric",
                "description",
                "ms",
                OtelJavaGaugeData.createDoubleGaugeData(listOf(doublePoint))
            )
        )
        assertEquals(1.25, assertIs<GaugeData.DoubleGaugeData>(doubles.data).points.single().value)
    }

    @Test
    fun `sums preserve temporality and monotonicity`() {
        for (temporality in OtelJavaAggregationTemporality.entries) {
            val expected = AggregationTemporality.valueOf(temporality.name)
            for (monotonic in listOf(true, false)) {
                val longs = adapt(
                    OtelJavaImmutableMetricData.createLongSum(
                        resource,
                        scope,
                        "metric",
                        "description",
                        "ms",
                        OtelJavaSumData.createLongSumData(monotonic, temporality, listOf(longPoint))
                    )
                )
                val longSum = assertIs<SumData.LongSumData>(longs.data)
                assertEquals(monotonic, longSum.isMonotonic)
                assertEquals(expected, longSum.aggregationTemporality)
                assertEquals(Long.MAX_VALUE, longSum.points.single().value)
                val doubles = adapt(
                    OtelJavaImmutableMetricData.createDoubleSum(
                        resource,
                        scope,
                        "metric",
                        "description",
                        "ms",
                        OtelJavaSumData.createDoubleSumData(monotonic, temporality, listOf(doublePoint))
                    )
                )
                val doubleSum = assertIs<SumData.DoubleSumData>(doubles.data)
                assertEquals(monotonic, doubleSum.isMonotonic)
                assertEquals(expected, doubleSum.aggregationTemporality)
                assertEquals(1.25, doubleSum.points.single().value)
            }
        }
    }

    @Test
    fun `histograms preserve buckets and optional extrema`() {
        for (hasMin in listOf(true, false)) {
            for (hasMax in listOf(true, false)) {
                val point = OtelJavaHistogramPointData.create(
                    10,
                    20,
                    attributes,
                    15.0,
                    hasMin,
                    1.0,
                    hasMax,
                    4.0,
                    listOf(2.0, 3.0),
                    listOf(1L, 2L, 3L)
                )
                for (temporality in OtelJavaAggregationTemporality.entries) {
                    val histogram = assertIs<HistogramData>(
                        adapt(
                            OtelJavaImmutableMetricData.createDoubleHistogram(
                                resource,
                                scope,
                                "metric",
                                "description",
                                "ms",
                                OtelJavaHistogramData.create(temporality, listOf(point))
                            )
                        ).data
                    )
                    assertEquals(AggregationTemporality.valueOf(temporality.name), histogram.aggregationTemporality)
                    val converted = histogram.points.single()
                    assertEquals(6L, converted.count)
                    assertEquals(15.0, converted.sum)
                    assertEquals(1.0.takeIf { hasMin }, converted.min)
                    assertEquals(4.0.takeIf { hasMax }, converted.max)
                    assertEquals(listOf(2.0, 3.0), converted.boundaries)
                    assertEquals(listOf(1L, 2L, 3L), converted.counts)
                }
            }
        }
    }

    @Test
    fun `exponential histograms preserve scale zeroes and signed buckets`() {
        for (hasExtrema in listOf(true, false)) {
            val point = OtelJavaExponentialHistogramPointData.create(
                -1,
                5.0,
                4,
                hasExtrema,
                -4.0,
                hasExtrema,
                8.0,
                OtelJavaExponentialHistogramBuckets.create(-1, -2, listOf(1L, 2L)),
                OtelJavaExponentialHistogramBuckets.create(-1, 3, listOf(3L)),
                10,
                20,
                attributes,
                emptyList()
            )
            for (temporality in OtelJavaAggregationTemporality.entries) {
                val histogram = assertIs<ExponentialHistogramData>(
                    adapt(
                        OtelJavaImmutableMetricData.createExponentialHistogram(
                            resource,
                            scope,
                            "metric",
                            "description",
                            "ms",
                            OtelJavaExponentialHistogramData.create(temporality, listOf(point))
                        )
                    ).data
                )
                assertEquals(AggregationTemporality.valueOf(temporality.name), histogram.aggregationTemporality)
                val converted = histogram.points.single()
                assertEquals(-1, converted.scale)
                assertEquals(10L, converted.count)
                assertEquals(5.0, converted.sum)
                assertEquals((-4.0).takeIf { hasExtrema }, converted.min)
                assertEquals(8.0.takeIf { hasExtrema }, converted.max)
                assertEquals(4L, converted.zeroCount)
                assertEquals(0.0, converted.zeroThreshold)
                assertEquals(-2, converted.positiveBuckets.offset)
                assertEquals(listOf(1L, 2L), converted.positiveBuckets.bucketCounts)
                assertEquals(3, converted.negativeBuckets.offset)
                assertEquals(listOf(3L), converted.negativeBuckets.bucketCounts)
            }
        }
    }

    @Test
    fun `empty points and metadata remain empty`() {
        val adapter = assertNotNull(
            MetricDataAdapter.create(
                OtelJavaImmutableMetricData.createLongGauge(
                    resource,
                    scope,
                    "metric",
                    "",
                    "",
                    OtelJavaGaugeData.createLongGaugeData(emptyList())
                ),
                NoopSdkErrorHandler,
            )
        )
        assertTrue(adapter.isEmpty)
        assertEquals("", adapter.description)
        assertEquals("", adapter.unit)
    }

    @Test
    fun `exponential bucket counts are snapshotted`() {
        val counts = mutableListOf(1L, 2L)
        val adapter = ExponentialHistogramBucketsAdapter(OtelJavaExponentialHistogramBuckets.create(0, 0, counts))
        counts[0] = 99L
        assertEquals(listOf(1L, 2L), adapter.bucketCounts)
    }

    @Test
    fun `legacy summaries are dropped and reported`() {
        val handler = FakeSdkErrorHandler()
        val summary = OtelJavaImmutableMetricData.createDoubleSummary(
            resource,
            scope,
            "metric",
            "",
            "",
            OtelJavaSummaryData.create(emptyList())
        )
        assertNull(MetricDataAdapter.create(summary, handler))
        val error = handler.apiMisuses.single()
        assertEquals("Summary metrics are not supported by opentelemetry-kotlin; dropping metric.", error.message)
        assertEquals(SdkErrorSeverity.WARNING, error.severity)
    }

    private fun adapt(impl: OtelJavaMetricData): MetricData {
        val handler = FakeSdkErrorHandler()
        val adapter = assertNotNull(MetricDataAdapter.create(impl, handler))
        assertEquals("metric", adapter.name)
        assertEquals("description", adapter.description)
        assertEquals("ms", adapter.unit)
        assertEquals(mapOf("key" to "value"), adapter.resource.attributes)
        assertEquals("resource-schema", adapter.resource.schemaUrl)
        assertEquals("scope", adapter.instrumentationScopeInfo.name)
        assertEquals("1.0", adapter.instrumentationScopeInfo.version)
        assertEquals("scope-schema", adapter.instrumentationScopeInfo.schemaUrl)
        assertEquals(mapOf("key" to "value"), adapter.instrumentationScopeInfo.attributes)
        assertFalse(adapter.isEmpty)
        assertFalse(handler.hasErrors())
        val point = adapter.data.points.single()
        assertEquals(10L, point.startEpochNanos)
        assertEquals(20L, point.epochNanos)
        assertEquals(mapOf("key" to "value"), point.attributes)
        return adapter
    }
}
