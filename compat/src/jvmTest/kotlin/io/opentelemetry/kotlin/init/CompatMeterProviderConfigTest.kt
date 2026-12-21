package io.opentelemetry.kotlin.init

import io.opentelemetry.kotlin.NoopOpenTelemetry
import io.opentelemetry.kotlin.clock.FakeClock
import io.opentelemetry.kotlin.error.FakeSdkErrorHandler
import io.opentelemetry.kotlin.error.NoopSdkErrorHandler
import io.opentelemetry.kotlin.error.SdkErrorSeverity
import io.opentelemetry.kotlin.metrics.MeterConfig
import io.opentelemetry.kotlin.metrics.export.FakeMetricReader
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertSame

internal class CompatMeterProviderConfigTest {

    private val clock = FakeClock()

    @Test
    fun `disabled scopes receive the no-op meter`() {
        val provider = CompatMeterProviderConfig(clock, NoopSdkErrorHandler).apply {
            meterConfigurator { scope ->
                object : MeterConfig {
                    override val enabled = scope.name != "disabled"
                }
            }
        }.build(clock)
        val noop = NoopOpenTelemetry.meterProvider.getMeter("")
        assertSame(noop, provider.getMeter("disabled"))
        assertNotEquals(noop, provider.getMeter("enabled"))
    }

    @Test
    fun `Kotlin metric reader is ignored with a warning`() {
        val errors = FakeSdkErrorHandler()
        var created = false
        CompatMeterProviderConfig(clock, errors).apply {
            metricReader {
                created = true
                FakeMetricReader()
            }
        }.build(clock)

        assertFalse(created)
        val warning = errors.apiMisuses.single()
        assertEquals("MeterProviderConfigDsl.metricReader", warning.api)
        assertEquals(SdkErrorSeverity.WARNING, warning.severity)
    }

    @Test
    fun `service name is unset by default`() {
        val cfg = CompatMeterProviderConfig(clock, NoopSdkErrorHandler)
        assertNull(cfg.serviceName)
    }

    @Test
    fun `serviceName setter updates getter`() {
        val cfg = CompatMeterProviderConfig(clock, NoopSdkErrorHandler).apply {
            serviceName = "my-service"
        }
        assertEquals("my-service", cfg.serviceName)
    }

    @Test
    fun `built MeterProvider caches meters by scope name`() {
        val provider = CompatMeterProviderConfig(clock, NoopSdkErrorHandler).build(clock)
        val first = provider.getMeter("name")
        val second = provider.getMeter("name")
        val third = provider.getMeter("other")
        assertSame(first, second)
        assertNotEquals(first, third)
    }

    @Test
    fun `built MeterProvider caches meters by version`() {
        val provider = CompatMeterProviderConfig(clock, NoopSdkErrorHandler).build(clock)
        val first = provider.getMeter(name = "name", version = "0.1.0")
        val second = provider.getMeter(name = "name", version = "0.1.0")
        val third = provider.getMeter(name = "name", version = "0.2.0")
        assertSame(first, second)
        assertNotEquals(first, third)
    }

    @Test
    fun `built MeterProvider caches meters by schemaUrl`() {
        val provider = CompatMeterProviderConfig(clock, NoopSdkErrorHandler).build(clock)
        val first = provider.getMeter(name = "name", schemaUrl = "https://example.com/foo")
        val second = provider.getMeter(name = "name", schemaUrl = "https://example.com/foo")
        val third = provider.getMeter(name = "name", schemaUrl = "https://example.com/bar")
        assertSame(first, second)
        assertNotEquals(first, third)
    }
}
