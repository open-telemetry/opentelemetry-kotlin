package io.opentelemetry.kotlin.init

import io.opentelemetry.kotlin.behavior.OpenTelemetryBehavior
import io.opentelemetry.kotlin.behavior.metrics.MeterProviderBehavior
import io.opentelemetry.kotlin.clock.FakeClock
import io.opentelemetry.kotlin.context.Context
import io.opentelemetry.kotlin.export.OperationResultCode
import io.opentelemetry.kotlin.export.TelemetryCloseable
import io.opentelemetry.kotlin.metrics.ExemplarFilter
import io.opentelemetry.kotlin.metrics.MeterProviderAdapter
import io.opentelemetry.kotlin.metrics.data.SumData
import io.opentelemetry.kotlin.metrics.export.FakeMetricExporter
import io.opentelemetry.kotlin.tracing.Span
import io.opentelemetry.kotlin.tracing.SpanContext
import kotlinx.coroutines.runBlocking
import java.util.concurrent.TimeUnit
import kotlin.test.Test
import kotlin.test.assertEquals

internal class CompatExemplarFilterTest {

    @Test
    fun `resolved exemplar filters control Java exemplar sampling`() = runBlocking {
        for (filter in listOf(null) + ExemplarFilter.entries) {
            for (override in listOf(null) + ExemplarFilter.entries) {
                for (sampled in listOf(true, false)) {
                    val clock = FakeClock()
                    val exporter = FakeMetricExporter()
                    val config = CompatOpenTelemetryConfig()
                    if (override != null) {
                        config.meterProvider { exemplarFilter = override }
                    }
                    config.meterProviderConfig.addMetricReader(exporter, intervalMs = TimeUnit.DAYS.toMillis(1))
                    val behavior = OpenTelemetryBehavior(meterProvider = MeterProviderBehavior(exemplarFilter = filter))
                    val spanContext = SpanContext.create("12345678901234567890123456789012", "1234567890123456") {
                        isSampled = sampled
                    }
                    val context = Span.storeInContext(Context.root(), Span.nonRecording(spanContext))
                    val resolved = override ?: filter ?: ExemplarFilter.TRACE_BASED
                    val expected = when (resolved) {
                        ExemplarFilter.ALWAYS_ON -> 1
                        ExemplarFilter.ALWAYS_OFF -> 0
                        ExemplarFilter.TRACE_BASED -> if (sampled) {
                            1
                        } else {
                            0
                        }
                    }

                    val provider = MeterProviderAdapter(
                        CompatSdkConfigFactory(config, behavior, clock).buildMeterProvider(),
                        config.sdkErrorHandler,
                    )
                    val lifecycle: TelemetryCloseable = provider
                    try {
                        provider.getMeter("test").createLongUpDownCounter("counter").add(1, context)
                        assertEquals(OperationResultCode.Success, lifecycle.forceFlush())

                        val data = exporter.exportCalls.single().single().data as SumData.LongSumData
                        assertEquals(expected, data.points.single().exemplars.size)
                    } finally {
                        assertEquals(OperationResultCode.Success, lifecycle.shutdown())
                    }
                }
            }
        }
    }
}
