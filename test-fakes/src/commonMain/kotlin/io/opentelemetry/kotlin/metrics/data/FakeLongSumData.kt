package io.opentelemetry.kotlin.metrics.data

class FakeLongSumData(
    override val points: List<LongPoint> = listOf(FakeLongPoint()),
    override val isMonotonic: Boolean = true,
    override val aggregationTemporality: AggregationTemporality = AggregationTemporality.CUMULATIVE,
) : SumData.LongSumData
