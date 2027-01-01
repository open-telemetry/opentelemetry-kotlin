package io.opentelemetry.kotlin.metrics.data

class FakeHistogramPoint(
    override val count: Long = 4,
    override val sum: Double? = 10.0,
    override val min: Double? = 1.0,
    override val max: Double? = 4.0,
    override val boundaries: List<Double> = listOf(2.0, 3.0),
    override val counts: List<Long> = listOf(1, 1, 2),
    override val attributes: Map<String, Any> = mapOf("key" to "value"),
    override val startEpochNanos: Long = 1000,
    override val epochNanos: Long = 2000,
    override val exemplars: List<ExemplarData> = emptyList(),
) : HistogramPoint
