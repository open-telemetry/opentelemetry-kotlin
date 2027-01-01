package io.opentelemetry.kotlin.metrics.data

class FakeExponentialHistogramData(
    override val points: List<ExponentialHistogramPoint> = listOf(FakeExponentialHistogramPoint()),
    override val aggregationTemporality: AggregationTemporality = AggregationTemporality.CUMULATIVE,
) : ExponentialHistogramData
