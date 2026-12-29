package io.opentelemetry.kotlin.metrics.data

class FakeLongGaugeData(
    override val points: List<LongPoint> = listOf(FakeLongPoint()),
) : GaugeData.LongGaugeData
