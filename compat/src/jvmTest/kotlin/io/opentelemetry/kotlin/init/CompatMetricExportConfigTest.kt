package io.opentelemetry.kotlin.init

import io.opentelemetry.kotlin.behavior.ConsoleExporterBehavior
import io.opentelemetry.kotlin.behavior.metrics.MetricReaderBehavior
import io.opentelemetry.kotlin.behavior.metrics.PeriodicMetricReaderBehavior
import io.opentelemetry.kotlin.behavior.metrics.PullMetricReaderBehavior
import io.opentelemetry.kotlin.behavior.metrics.PushMetricExporterBehavior
import io.opentelemetry.kotlin.clock.FakeClock
import io.opentelemetry.kotlin.error.FakeSdkErrorHandler
import io.opentelemetry.kotlin.export.OperationResultCode
import io.opentelemetry.kotlin.metrics.MeterProviderAdapter
import io.opentelemetry.kotlin.metrics.data.SumData
import io.opentelemetry.kotlin.metrics.export.FakeMetricExporter
import kotlinx.coroutines.runBlocking
import java.util.concurrent.TimeUnit
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

internal class CompatMetricExportConfigTest {
    private val clock = FakeClock(time = 42)
    private val errors = FakeSdkErrorHandler()

    // Explicit flushes drive these tests; automatic collection is delayed beyond a CI job's lifetime.
    private val intervalMs = TimeUnit.DAYS.toMillis(1)

    @Test
    fun `factory wires distinct exporters with merged resource scope and clock`() = runBlocking {
        val first = FakeMetricExporter()
        val second = FakeMetricExporter()
        val cfg = CompatOpenTelemetryConfig().apply {
            errorHandler(errors)
            resource {
                setStringAttribute("shared", "global")
                setStringAttribute("global", "retained")
            }
            meterProvider {
                serviceName = "metric-service"
                resource { setStringAttribute("shared", "metric") }
            }
        }
        cfg.meterProviderConfig.addMetricReader(first, intervalMs = intervalMs, maxExportBatchSize = 1)
        cfg.meterProviderConfig.addMetricReader(second, intervalMs = intervalMs, maxExportBatchSize = 2)
        val provider = MeterProviderAdapter(
            CompatSdkConfigFactory(cfg, cfg.toBehavior(), clock).buildMeterProvider(),
            errors,
        )
        try {
            assertEquals(OperationResultCode.Success, provider.forceFlush())
            first.exportCalls.clear()
            second.exportCalls.clear()

            provider.getMeter("test", version = "1.0").createLongUpDownCounter("active").add(7)
            provider.getMeter("test", version = "1.0").createLongUpDownCounter("queued").add(3)
            assertEquals(OperationResultCode.Success, provider.forceFlush())

            // Both readers receive both streams, using their own batch sizes.
            val firstMetrics = first.exportCalls.flatten().filter { it.instrumentationScopeInfo.name == "test" }
            val secondMetrics = second.exportCalls.flatten().filter { it.instrumentationScopeInfo.name == "test" }
            val firstBatchSizes = first.exportCalls.map { batch -> batch.sumOf { it.data.points.size } }
            val secondBatchSizes = second.exportCalls.map { batch -> batch.sumOf { it.data.points.size } }
            assertTrue(firstBatchSizes.all { it == 1 })
            assertTrue(secondBatchSizes.all { it in 1..2 })
            assertTrue(secondBatchSizes.any { it == 2 })
            assertEquals(2, firstMetrics.size)
            assertEquals(2, secondMetrics.size)
            assertEquals(setOf("active", "queued"), firstMetrics.map { it.name }.toSet())
            assertEquals(setOf("active", "queued"), secondMetrics.map { it.name }.toSet())

            // Provider attributes override global values while retaining global and SDK attributes.
            val metric = firstMetrics.single { it.name == "active" }
            assertEquals("metric-service", metric.resource.attributes["service.name"])
            assertEquals("metric", metric.resource.attributes["shared"])
            assertEquals("retained", metric.resource.attributes["global"])
            assertTrue(metric.resource.attributes.containsKey("telemetry.sdk.name"))

            // Exported metrics retain the meter's instrumentation scope.
            assertEquals("test", metric.instrumentationScopeInfo.name)
            assertEquals("1.0", metric.instrumentationScopeInfo.version)

            // The point retains its recorded value and uses the configured clock.
            val point = assertIs<SumData.LongSumData>(metric.data).points.single()
            assertEquals(7L, point.value)
            assertEquals(42L, point.epochNanos)
        } finally {
            assertEquals(OperationResultCode.Success, provider.shutdown())
        }

        // Provider shutdown closes both exporters.
        assertEquals(1, first.shutdownCalls)
        assertEquals(1, second.shutdownCalls)
    }

    @Test
    fun `invalid interval is reported during configuration`() = runBlocking {
        val cfg = CompatMeterProviderConfig(clock, errors).apply {
            addMetricReader(FakeMetricExporter(), intervalMs = 0)
        }
        assertEquals(1, errors.apiMisuses.size)
        assertTrue(errors.apiMisuses.single().message.contains("intervalMs"))
        val provider = cfg.build(clock).toKotlinProvider(errors)
        assertEquals(OperationResultCode.Success, provider.shutdown())
    }

    @Test
    fun `invalid timeout and batch size are reported and use defaults`() = runBlocking {
        val exporter = FakeMetricExporter()
        val provider = CompatMeterProviderConfig(clock, errors).apply {
            addMetricReader(exporter, intervalMs = intervalMs, timeoutMs = -1, maxExportBatchSize = 0)
        }.build(clock).toKotlinProvider(errors)
        try {
            provider.getMeter("test").createLongUpDownCounter("fallback").add(1)
            assertEquals(OperationResultCode.Success, provider.forceFlush())
            assertEquals("fallback", exporter.exportCalls.single().single().name)
            assertEquals(2, errors.apiMisuses.size)
            assertTrue(errors.apiMisuses.any { it.message.contains("timeoutMs") })
            assertTrue(errors.apiMisuses.any { it.message.contains("maxExportBatchSize") })
        } finally {
            provider.shutdown()
        }
    }

    @Test
    fun `console reader defaults to a 10 second interval`() = runBlocking {
        assertEquals(TimeUnit.SECONDS.toNanos(10), consoleReaderIntervalNanos(interval = null))
    }

    @Test
    fun `console reader keeps a configured interval`() = runBlocking {
        assertEquals(TimeUnit.SECONDS.toNanos(30), consoleReaderIntervalNanos(interval = 30_000))
    }

    @Test
    fun `other readers keep the 60 second default interval`() = runBlocking {
        val provider = CompatMeterProviderConfig(clock, errors).apply {
            addMetricReader(FakeMetricExporter())
        }.build(clock).toKotlinProvider()
        try {
            assertEquals(TimeUnit.SECONDS.toNanos(60), provider.readerIntervalNanos())
        } finally {
            provider.shutdown()
        }
    }

    private suspend fun consoleReaderIntervalNanos(interval: Long?): Long {
        val console = PushMetricExporterBehavior(console = ConsoleExporterBehavior())
        val reader =
            MetricReaderBehavior(periodic = PeriodicMetricReaderBehavior(interval = interval, exporter = console))
        val provider: MeterProviderAdapter = CompatMeterProviderConfig(clock, errors).apply {
            applyResolvedReaders(listOf(reader))
        }.build(clock).toKotlinProvider()
        try {
            return provider.readerIntervalNanos()
        } finally {
            provider.shutdown()
        }
    }

    // The Java reader exposes its interval only through toString().
    private fun MeterProviderAdapter.readerIntervalNanos(): Long =
        Regex("intervalNanos=(\\d+)").find(impl.toString())!!.groupValues[1].toLong()

    @Test
    fun `unsupported readers are reported without discarding configured exporters`() = runBlocking {
        val exporter = FakeMetricExporter()
        val cfg = CompatMeterProviderConfig(clock, errors).apply {
            addMetricReader(exporter, intervalMs = intervalMs)
            applyResolvedReaders(
                listOf(
                    MetricReaderBehavior(pull = PullMetricReaderBehavior()),
                    MetricReaderBehavior(periodic = PeriodicMetricReaderBehavior()),
                    MetricReaderBehavior(),
                )
            )
        }
        assertEquals(3, errors.apiMisuses.size)
        assertTrue(errors.apiMisuses.any { it.message.contains("Pull metric readers") })
        val provider = cfg.build(clock).toKotlinProvider(errors)
        try {
            provider.getMeter("test").createLongUpDownCounter("configured").add(1)
            assertEquals(OperationResultCode.Success, provider.forceFlush())
            assertEquals("configured", exporter.exportCalls.single().single().name)
        } finally {
            provider.shutdown()
        }
    }

    @Test
    fun `exporter failures propagate through provider flush and shutdown`() = runBlocking {
        val exporter = FakeMetricExporter(
            exportReturnValue = { OperationResultCode.Failure },
            shutdownReturnValue = { OperationResultCode.Failure },
        )
        val provider = CompatMeterProviderConfig(clock, errors).apply {
            addMetricReader(exporter, intervalMs = intervalMs)
        }.build(clock).toKotlinProvider(errors)
        try {
            provider.getMeter("test").createLongUpDownCounter("failure").add(1)
            assertEquals(OperationResultCode.Failure, provider.forceFlush())
            assertEquals("failure", exporter.exportCalls.single().single().name)
        } finally {
            assertEquals(OperationResultCode.Failure, provider.shutdown())
        }
        assertEquals(1, exporter.shutdownCalls)
    }
}
