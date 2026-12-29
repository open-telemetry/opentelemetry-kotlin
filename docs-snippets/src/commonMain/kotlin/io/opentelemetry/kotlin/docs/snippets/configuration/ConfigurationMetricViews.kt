package io.opentelemetry.kotlin.docs.snippets.configuration

import io.opentelemetry.kotlin.OpenTelemetrySdk
import io.opentelemetry.kotlin.createOpenTelemetry
import io.opentelemetry.kotlin.init.ViewAggregation
import io.opentelemetry.kotlin.metrics.instrument.InstrumentKind

// region configuration-metric-views
fun initWithMetricViews(): OpenTelemetrySdk = createOpenTelemetry {
    meterProvider {
        view {
            selector {
                meterName = "checkout"
                name = "http.active_requests"
                kind = InstrumentKind.UP_DOWN_COUNTER
            }
            stream {
                name = "checkout.active_requests"
                attributeKeys = setOf("http.route")
                aggregation = ViewAggregation.SUM
            }
        }
    }
}
// end-region
