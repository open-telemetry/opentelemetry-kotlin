package io.opentelemetry.kotlin.metrics.export

import io.opentelemetry.kotlin.InstrumentationScopeInfo
import io.opentelemetry.kotlin.metrics.data.AggregationTemporality
import io.opentelemetry.kotlin.metrics.data.Data
import io.opentelemetry.kotlin.metrics.data.DoublePoint
import io.opentelemetry.kotlin.metrics.data.ExemplarData
import io.opentelemetry.kotlin.metrics.data.ExponentialHistogramBuckets
import io.opentelemetry.kotlin.metrics.data.ExponentialHistogramData
import io.opentelemetry.kotlin.metrics.data.ExponentialHistogramPoint
import io.opentelemetry.kotlin.metrics.data.GaugeData
import io.opentelemetry.kotlin.metrics.data.HistogramData
import io.opentelemetry.kotlin.metrics.data.HistogramPoint
import io.opentelemetry.kotlin.metrics.data.LongPoint
import io.opentelemetry.kotlin.metrics.data.MetricData
import io.opentelemetry.kotlin.metrics.data.PointData
import io.opentelemetry.kotlin.metrics.data.SumData
import io.opentelemetry.kotlin.proto.collector.metrics.v1.ExportMetricsServiceRequest
import io.opentelemetry.kotlin.proto.metrics.v1.AggregationTemporality.AGGREGATION_TEMPORALITY_CUMULATIVE
import io.opentelemetry.kotlin.proto.metrics.v1.AggregationTemporality.AGGREGATION_TEMPORALITY_DELTA
import io.opentelemetry.kotlin.resource.Resource
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class MetricDataProtobufConversionTest {

    private val resource = FakeResource(mapOf("service.name" to "test-service"), "https://example.com/res")
    private val scope = FakeInstrumentationScopeInfo("test-scope", "1.0.0", "https://example.com/scope")

    @Test
    fun testLongGaugeConversion() {
        val metric = FakeMetricData(
            resource = resource,
            instrumentationScopeInfo = scope,
            name = "cpu.count",
            description = "CPU count",
            unit = "{cpu}",
            data = FakeLongGaugeData(
                listOf(FakeLongPoint(100L, 200L, 4L, mapOf("core" to "0")))
            ),
        )

        val proto = metric.toProtobuf()
        assertEquals("cpu.count", proto.name)
        assertEquals("CPU count", proto.description)
        assertEquals("{cpu}", proto.unit)
        val gauge = assertNotNull(proto.gauge)
        assertEquals(1, gauge.data_points.size)
        val point = gauge.data_points[0]
        assertEquals(100L, point.start_time_unix_nano)
        assertEquals(200L, point.time_unix_nano)
        assertEquals(4L, point.as_int)
        assertNull(point.as_double)
        assertEquals(1, point.attributes.size)
        assertEquals("core", point.attributes[0].key)
    }

    @Test
    fun testDoubleGaugeConversion() {
        val metric = FakeMetricData(
            resource = resource,
            instrumentationScopeInfo = scope,
            name = "memory.usage",
            description = null,
            unit = null,
            data = FakeDoubleGaugeData(
                listOf(FakeDoublePoint(10L, 20L, 12.5))
            ),
        )

        val proto = metric.toProtobuf()
        assertEquals("memory.usage", proto.name)
        assertEquals("", proto.description)
        assertEquals("", proto.unit)
        val gauge = assertNotNull(proto.gauge)
        assertEquals(12.5, gauge.data_points[0].as_double)
        assertNull(gauge.data_points[0].as_int)
    }

    @Test
    fun testLongAndDoubleSumConversion() {
        val longSum = FakeMetricData(
            resource = resource,
            instrumentationScopeInfo = scope,
            name = "requests",
            description = "Total requests",
            unit = "1",
            data = FakeLongSumData(
                points = listOf(FakeLongPoint(1L, 2L, 99L)),
                isMonotonic = true,
                aggregationTemporality = AggregationTemporality.CUMULATIVE,
            ),
        ).toProtobuf()

        val protoLongSum = assertNotNull(longSum.sum)
        assertTrue(protoLongSum.is_monotonic)
        assertEquals(AGGREGATION_TEMPORALITY_CUMULATIVE, protoLongSum.aggregation_temporality)
        assertEquals(99L, protoLongSum.data_points[0].as_int)

        val doubleSum = FakeMetricData(
            resource = resource,
            instrumentationScopeInfo = scope,
            name = "delta.sum",
            description = null,
            unit = null,
            data = FakeDoubleSumData(
                points = listOf(FakeDoublePoint(1L, 2L, -3.5)),
                isMonotonic = false,
                aggregationTemporality = AggregationTemporality.DELTA,
            ),
        ).toProtobuf()

        val protoDoubleSum = assertNotNull(doubleSum.sum)
        assertEquals(false, protoDoubleSum.is_monotonic)
        assertEquals(AGGREGATION_TEMPORALITY_DELTA, protoDoubleSum.aggregation_temporality)
        assertEquals(-3.5, protoDoubleSum.data_points[0].as_double)
    }

    @Test
    fun testHistogramConversion() {
        val metric = FakeMetricData(
            resource = resource,
            instrumentationScopeInfo = scope,
            name = "http.duration",
            description = "Request duration",
            unit = "ms",
            data = FakeHistogramData(
                points = listOf(
                    FakeHistogramPoint(
                        startEpochNanos = 100L,
                        epochNanos = 200L,
                        count = 3L,
                        sum = 15.0,
                        min = 1.0,
                        max = 10.0,
                        boundaries = listOf(5.0, 10.0),
                        counts = listOf(1L, 2L, 0L),
                    )
                ),
                aggregationTemporality = AggregationTemporality.DELTA,
            ),
        )

        val proto = metric.toProtobuf()
        val histogram = assertNotNull(proto.histogram)
        assertEquals(AGGREGATION_TEMPORALITY_DELTA, histogram.aggregation_temporality)
        val point = histogram.data_points[0]
        assertEquals(3L, point.count)
        assertEquals(15.0, point.sum)
        assertEquals(1.0, point.min)
        assertEquals(10.0, point.max)
        assertEquals(listOf(5.0, 10.0), point.explicit_bounds)
        assertEquals(listOf(1L, 2L, 0L), point.bucket_counts)
    }

    @Test
    fun testExponentialHistogramConversion() {
        val metric = FakeMetricData(
            resource = resource,
            instrumentationScopeInfo = scope,
            name = "http.exp_duration",
            description = null,
            unit = "s",
            data = FakeExponentialHistogramData(
                points = listOf(
                    FakeExponentialHistogramPoint(
                        startEpochNanos = 50L,
                        epochNanos = 150L,
                        scale = 2,
                        count = 5L,
                        sum = 25.0,
                        min = 0.5,
                        max = 12.0,
                        zeroCount = 1L,
                        zeroThreshold = 0.01,
                        positiveBuckets = FakeExponentialHistogramBuckets(offset = 1, bucketCounts = listOf(2L, 1L)),
                        negativeBuckets = FakeExponentialHistogramBuckets(offset = -1, bucketCounts = listOf(1L)),
                    )
                ),
                aggregationTemporality = AggregationTemporality.CUMULATIVE,
            ),
        )

        val proto = metric.toProtobuf()
        val expHistogram = assertNotNull(proto.exponential_histogram)
        assertEquals(AGGREGATION_TEMPORALITY_CUMULATIVE, expHistogram.aggregation_temporality)
        val point = expHistogram.data_points[0]
        assertEquals(2, point.scale)
        assertEquals(5L, point.count)
        assertEquals(25.0, point.sum)
        assertEquals(0.5, point.min)
        assertEquals(12.0, point.max)
        assertEquals(1L, point.zero_count)
        assertEquals(0.01, point.zero_threshold)
        assertEquals(1, point.positive?.offset)
        assertEquals(listOf(2L, 1L), point.positive?.bucket_counts)
        assertEquals(-1, point.negative?.offset)
        assertEquals(listOf(1L), point.negative?.bucket_counts)
    }

    @Test
    fun testRequestGroupingByResourceAndScope() {
        val res1 = FakeResource(mapOf("service.name" to "svc-a"), "https://res/1")
        val res2 = FakeResource(mapOf("service.name" to "svc-b"), null)
        val scope1 = FakeInstrumentationScopeInfo("scope-1", "1.0", "https://scope/1")
        val scope2 = FakeInstrumentationScopeInfo("scope-2", "2.0", null)

        val metrics = listOf(
            FakeMetricData(res1, scope1, "m1", null, null, FakeLongGaugeData(emptyList())),
            FakeMetricData(res1, scope1, "m2", null, null, FakeLongGaugeData(emptyList())),
            FakeMetricData(res1, scope2, "m3", null, null, FakeLongGaugeData(emptyList())),
            FakeMetricData(res2, scope1, "m4", null, null, FakeLongGaugeData(emptyList())),
        )

        val bytes = metrics.toProtobufByteArray()
        val decoded = ExportMetricsServiceRequest.ADAPTER.decode(bytes)
        assertEquals(2, decoded.resource_metrics.size)
        assertEquals(2, decoded.resource_metrics[0].scope_metrics.size)
        assertEquals(2, decoded.resource_metrics[0].scope_metrics[0].metrics.size)
        assertEquals(1, decoded.resource_metrics[0].scope_metrics[1].metrics.size)
        assertEquals(1, decoded.resource_metrics[1].scope_metrics.size)
        assertEquals("https://res/1", decoded.resource_metrics[0].schema_url)
        assertEquals("https://scope/1", decoded.resource_metrics[0].scope_metrics[0].schema_url)
    }
}

private data class FakeResource(
    override val attributes: Map<String, Any>,
    override val schemaUrl: String?,
) : Resource {
    override fun asNewResource(action: io.opentelemetry.kotlin.resource.MutableResource.() -> Unit): Resource = this
    override fun merge(other: Resource): Resource = this
}

private data class FakeInstrumentationScopeInfo(
    override val name: String,
    override val version: String?,
    override val schemaUrl: String?,
    override val attributes: Map<String, Any> = emptyMap(),
    override val droppedAttributesCount: Int = 0,
) : InstrumentationScopeInfo

private data class FakeMetricData(
    override val resource: Resource,
    override val instrumentationScopeInfo: InstrumentationScopeInfo,
    override val name: String,
    override val description: String?,
    override val unit: String?,
    override val data: Data<PointData>,
) : MetricData

private data class FakeLongGaugeData(override val points: List<LongPoint>) : GaugeData.LongGaugeData
private data class FakeDoubleGaugeData(override val points: List<DoublePoint>) : GaugeData.DoubleGaugeData

private data class FakeLongSumData(
    override val points: List<LongPoint>,
    override val isMonotonic: Boolean,
    override val aggregationTemporality: AggregationTemporality,
) : SumData.LongSumData

private data class FakeDoubleSumData(
    override val points: List<DoublePoint>,
    override val isMonotonic: Boolean,
    override val aggregationTemporality: AggregationTemporality,
) : SumData.DoubleSumData

private data class FakeHistogramData(
    override val points: List<HistogramPoint>,
    override val aggregationTemporality: AggregationTemporality,
) : HistogramData

private data class FakeExponentialHistogramData(
    override val points: List<ExponentialHistogramPoint>,
    override val aggregationTemporality: AggregationTemporality,
) : ExponentialHistogramData

private data class FakeLongPoint(
    override val startEpochNanos: Long,
    override val epochNanos: Long,
    override val value: Long,
    override val attributes: Map<String, Any> = emptyMap(),
    override val exemplars: List<ExemplarData> = emptyList(),
) : LongPoint

private data class FakeDoublePoint(
    override val startEpochNanos: Long,
    override val epochNanos: Long,
    override val value: Double,
    override val attributes: Map<String, Any> = emptyMap(),
    override val exemplars: List<ExemplarData> = emptyList(),
) : DoublePoint

private data class FakeHistogramPoint(
    override val startEpochNanos: Long,
    override val epochNanos: Long,
    override val count: Long,
    override val sum: Double?,
    override val min: Double?,
    override val max: Double?,
    override val boundaries: List<Double>,
    override val counts: List<Long>,
    override val attributes: Map<String, Any> = emptyMap(),
    override val exemplars: List<ExemplarData> = emptyList(),
) : HistogramPoint

private data class FakeExponentialHistogramPoint(
    override val startEpochNanos: Long,
    override val epochNanos: Long,
    override val scale: Int,
    override val count: Long,
    override val sum: Double?,
    override val min: Double?,
    override val max: Double?,
    override val zeroCount: Long,
    override val zeroThreshold: Double,
    override val positiveBuckets: ExponentialHistogramBuckets,
    override val negativeBuckets: ExponentialHistogramBuckets,
    override val attributes: Map<String, Any> = emptyMap(),
    override val exemplars: List<ExemplarData> = emptyList(),
) : ExponentialHistogramPoint

private data class FakeExponentialHistogramBuckets(
    override val offset: Int,
    override val bucketCounts: List<Long>,
) : ExponentialHistogramBuckets
