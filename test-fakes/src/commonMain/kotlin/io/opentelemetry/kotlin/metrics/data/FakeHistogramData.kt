package io.opentelemetry.kotlin.metrics.data

class FakeHistogramData(
    override val points: List<HistogramPoint> = listOf(FakeHistogramPoint()),
    override val aggregationTemporality: AggregationTemporality = AggregationTemporality.DELTA,
) : HistogramData
