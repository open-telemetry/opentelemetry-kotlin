package io.opentelemetry.kotlin.metrics.data

import io.opentelemetry.kotlin.FakeInstrumentationScopeInfo
import io.opentelemetry.kotlin.InstrumentationScopeInfo
import io.opentelemetry.kotlin.resource.FakeResource
import io.opentelemetry.kotlin.resource.Resource

class FakeMetricData(
    override val resource: Resource = FakeResource(),
    override val instrumentationScopeInfo: InstrumentationScopeInfo = FakeInstrumentationScopeInfo(),
    override val name: String = "metric",
    override val description: String? = "description",
    override val unit: String? = "1",
    override val data: Data<PointData> = FakeLongGaugeData(),
) : MetricData
