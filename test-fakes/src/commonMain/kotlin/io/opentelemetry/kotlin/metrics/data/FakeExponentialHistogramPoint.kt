package io.opentelemetry.kotlin.metrics.data

class FakeExponentialHistogramBuckets(
    override val offset: Int = 2,
    override val bucketCounts: List<Long> = listOf(1, 2),
) : ExponentialHistogramBuckets

class FakeExponentialHistogramPoint(
    override val scale: Int = 3,
    override val count: Long = 5,
    override val sum: Double? = 12.5,
    override val min: Double? = 0.5,
    override val max: Double? = 8.0,
    override val zeroCount: Long = 1,
    override val zeroThreshold: Double = 0.25,
    override val positiveBuckets: ExponentialHistogramBuckets = FakeExponentialHistogramBuckets(),
    override val negativeBuckets: ExponentialHistogramBuckets = FakeExponentialHistogramBuckets(-3, listOf(1)),
    override val attributes: Map<String, Any> = mapOf("key" to "value"),
    override val startEpochNanos: Long = 1000,
    override val epochNanos: Long = 2000,
    override val exemplars: List<ExemplarData> = emptyList(),
) : ExponentialHistogramPoint
