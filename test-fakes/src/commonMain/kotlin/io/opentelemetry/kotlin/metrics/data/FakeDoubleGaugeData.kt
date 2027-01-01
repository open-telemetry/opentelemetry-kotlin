package io.opentelemetry.kotlin.metrics.data

class FakeDoubleGaugeData(
    override val points: List<DoublePoint> = listOf(FakeDoublePoint()),
) : GaugeData.DoubleGaugeData
