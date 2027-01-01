package io.opentelemetry.kotlin.metrics.data

class FakeDoubleSumData(
    override val points: List<DoublePoint> = listOf(FakeDoublePoint()),
    override val isMonotonic: Boolean = false,
    override val aggregationTemporality: AggregationTemporality = AggregationTemporality.DELTA,
) : SumData.DoubleSumData
