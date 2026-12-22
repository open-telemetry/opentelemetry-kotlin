package io.opentelemetry.kotlin.init

import io.opentelemetry.kotlin.ExperimentalApi
import io.opentelemetry.kotlin.behavior.ConsoleExporterBehavior
import io.opentelemetry.kotlin.behavior.OpenTelemetryBehavior
import io.opentelemetry.kotlin.behavior.metrics.MeterProviderBehavior
import io.opentelemetry.kotlin.behavior.metrics.MetricReaderBehavior
import io.opentelemetry.kotlin.behavior.metrics.PeriodicMetricReaderBehavior
import io.opentelemetry.kotlin.behavior.metrics.PushMetricExporterBehavior
import io.opentelemetry.kotlin.error.FakeSdkErrorHandler
import io.opentelemetry.kotlin.error.SdkErrorSeverity
import io.opentelemetry.kotlin.metrics.export.FakeMetricReader
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertSame
import kotlin.test.assertTrue

@OptIn(ExperimentalApi::class)
internal class MetricReaderBehaviorConfigTest {

    private val consoleReader = MetricReaderBehavior(
        periodic = PeriodicMetricReaderBehavior(exporter = PushMetricExporterBehavior(console = ConsoleExporterBehavior())),
    )

    @Test
    fun `resolved readers are reported once because the SDK cannot build them yet`() {
        val errors = FakeSdkErrorHandler()

        val resolved = generateMetricsConfig(errors, readers = listOf(consoleReader, consoleReader))

        assertTrue(resolved.readers.isEmpty())
        val warning = errors.apiMisuses.single()
        assertEquals(SdkErrorSeverity.WARNING, warning.severity)
        assertTrue("OTEL_METRICS_EXPORTER" in warning.message, warning.message)
    }

    @Test
    fun `no warning when no readers are resolved`() {
        listOf(null, emptyList<MetricReaderBehavior>()).forEach { readers ->
            val errors = FakeSdkErrorHandler()

            generateMetricsConfig(errors, readers)

            assertEquals(emptyList(), errors.errors)
        }
    }

    @Test
    fun `readers registered through the DSL are still built`() {
        val errors = FakeSdkErrorHandler()
        val reader = FakeMetricReader()

        val resolved = generateMetricsConfig(errors, readers = listOf(consoleReader)) {
            meterProvider { metricReader { reader } }
        }

        assertSame(reader, resolved.readers.single())
        assertEquals(1, errors.apiMisuses.size)
    }

    private fun generateMetricsConfig(
        errors: FakeSdkErrorHandler,
        readers: List<MetricReaderBehavior>?,
        dsl: OpenTelemetryConfigImpl.() -> Unit = {},
    ) = OpenTelemetryConfigImpl().run {
        errorHandler(errors)
        dsl()
        val behavior = OpenTelemetryBehavior(meterProvider = MeterProviderBehavior(readers = readers))
        SdkConfigFactory(this, behavior).generateMetricsConfig()
    }
}
