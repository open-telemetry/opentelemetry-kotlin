package io.opentelemetry.kotlin.metrics.data

class FakeDoublePoint(
    override val value: Double = 1.0,
    override val attributes: Map<String, Any> = mapOf("key" to "value"),
    override val startEpochNanos: Long = 1000,
    override val epochNanos: Long = 2000,
    override val exemplars: List<ExemplarData> = emptyList(),
) : DoublePoint
