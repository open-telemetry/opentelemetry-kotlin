package io.opentelemetry.kotlin.init

import io.opentelemetry.kotlin.behavior.OpenTelemetryBehavior
import io.opentelemetry.kotlin.behavior.metrics.MeterProviderBehavior
import io.opentelemetry.kotlin.metrics.ExemplarFilter
import kotlin.test.Test
import kotlin.test.assertEquals

internal class ExemplarFilterConfigTest {

    @Test
    fun `exemplar filter defaults to trace based`() {
        val config = OpenTelemetryConfigImpl()

        val resolved = SdkConfigFactory(config, OpenTelemetryBehavior()).generateMetricsConfig()

        assertEquals(ExemplarFilter.TRACE_BASED, config.metricsConfig.exemplarFilter)
        assertEquals(ExemplarFilter.TRACE_BASED, resolved.exemplarFilter)
    }

    @Test
    fun `resolved exemplar filter is used unless the DSL overrides it`() {
        for (filter in ExemplarFilter.entries) {
            for (override in listOf(null) + ExemplarFilter.entries) {
                val config = OpenTelemetryConfigImpl()
                if (override != null) {
                    config.meterProvider { exemplarFilter = override }
                }
                val behavior = OpenTelemetryBehavior(meterProvider = MeterProviderBehavior(exemplarFilter = filter))

                val resolved = SdkConfigFactory(config, behavior).generateMetricsConfig()

                assertEquals(override ?: filter, resolved.exemplarFilter)
            }
        }
    }
}
