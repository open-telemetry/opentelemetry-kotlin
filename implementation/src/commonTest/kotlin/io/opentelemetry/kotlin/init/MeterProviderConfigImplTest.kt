package io.opentelemetry.kotlin.init

import io.opentelemetry.kotlin.assertHasSdkDefaultAttributes
import io.opentelemetry.kotlin.attributes.DEFAULT_ATTRIBUTE_LIMIT
import io.opentelemetry.kotlin.clock.FakeClock
import io.opentelemetry.kotlin.error.NoopSdkErrorHandler
import io.opentelemetry.kotlin.factory.ResourceFactoryImpl
import io.opentelemetry.kotlin.metrics.MeterConfigImpl
import io.opentelemetry.kotlin.metrics.MeterConfigurator
import io.opentelemetry.kotlin.metrics.export.FakeMetricReader
import io.opentelemetry.kotlin.resource.SdkMode
import io.opentelemetry.kotlin.resource.sdkDefaultResource
import io.opentelemetry.kotlin.sdkDefaultAttributes
import io.opentelemetry.kotlin.sdkDefaultSchemaUrl
import io.opentelemetry.kotlin.semconv.ServiceAttributes
import io.opentelemetry.kotlin.semconv.TelemetryAttributes
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertSame

internal class MeterProviderConfigImplTest {

    private val clock = FakeClock()
    private val base = ResourceFactoryImpl(NoopSdkErrorHandler).sdkDefaultResource(SdkMode.REGULAR)

    @Test
    fun testMeterConfiguratorIsPassedToMetricsConfig() {
        val provider = MeterProviderConfigImpl(clock, NoopSdkErrorHandler)
        val configurator = MeterConfigurator { MeterConfigImpl(false) }
        provider.meterConfigurator(configurator)
        assertSame(configurator, provider.generateMetricsConfig(base).meterConfigurator)
    }

    @Test
    fun testDefaultMetricsConfig() {
        val cfg = MeterProviderConfigImpl(clock, NoopSdkErrorHandler).generateMetricsConfig(base)
        assertEquals(sdkDefaultAttributes, cfg.resource.attributes)
        assertEquals(sdkDefaultSchemaUrl, cfg.resource.schemaUrl)
    }

    @Test
    fun readerFactoriesAddedDuringBuildDoNotAffectTheCurrentBuild() {
        val config = MeterProviderConfigImpl(clock, NoopSdkErrorHandler)
        val first = FakeMetricReader()
        val second = FakeMetricReader()
        config.metricReader {
            config.metricReader { FakeMetricReader() }
            first
        }
        config.metricReader { second }

        assertEquals(listOf(first, second), config.generateMetricsConfig(base).readers)
    }

    @Test
    fun testSdkDefaultAttributes() {
        val cfg = MeterProviderConfigImpl(clock, NoopSdkErrorHandler).generateMetricsConfig(base)
        assertHasSdkDefaultAttributes(cfg.resource.attributes)
    }

    @Test
    fun testOverrideMetricsConfig() {
        val schemaUrl = "https://example.com/schema"

        val cfg = MeterProviderConfigImpl(clock, NoopSdkErrorHandler).apply {
            resource(schemaUrl) {
                setStringAttribute("key", "value")
            }
        }.generateMetricsConfig(base)

        assertEquals(schemaUrl, cfg.resource.schemaUrl)
        assertEquals(sdkDefaultAttributes + mapOf("key" to "value"), cfg.resource.attributes)
    }

    @Test
    fun testResourceOverride() {
        val cfg = MeterProviderConfigImpl(clock, NoopSdkErrorHandler).apply {
            resource(mapOf("extra" to true))
        }.generateMetricsConfig(base)
        assertEquals(sdkDefaultAttributes + mapOf("extra" to true), cfg.resource.attributes)
    }

    @Test
    fun testSimpleResourceConfig() {
        val cfg = MeterProviderConfigImpl(clock, NoopSdkErrorHandler).apply {
            resource(mapOf("key" to "value"))
        }.generateMetricsConfig(base)
        assertEquals(sdkDefaultAttributes + mapOf("key" to "value"), cfg.resource.attributes)
    }

    @Test
    fun testNoResourceLimit() {
        val count = DEFAULT_ATTRIBUTE_LIMIT + 3
        val attrs = (0 until count).associate { "key$it" to "value$it" }
        val cfg = MeterProviderConfigImpl(clock, NoopSdkErrorHandler).apply {
            resource(attrs)
        }.generateMetricsConfig(base)
        assertEquals(count + sdkDefaultAttributes.size, cfg.resource.attributes.size)
    }

    @Test
    fun testSdkDefaultAttributesOverride() {
        val value = "my-custom-sdk"
        val cfg = MeterProviderConfigImpl(clock, NoopSdkErrorHandler).apply {
            resource(mapOf(TelemetryAttributes.TELEMETRY_SDK_NAME to value))
        }.generateMetricsConfig(base)
        assertEquals(value, cfg.resource.attributes[TelemetryAttributes.TELEMETRY_SDK_NAME])
    }

    @Test
    fun testServiceNameDefaults() {
        val value = "my-service"
        val cfg = MeterProviderConfigImpl(clock, NoopSdkErrorHandler).apply {
            resource(mapOf(ServiceAttributes.SERVICE_NAME to value))
        }.generateMetricsConfig(base)
        assertEquals(value, cfg.resource.attributes[ServiceAttributes.SERVICE_NAME])
    }

    @Test
    fun testServiceNameOverride() {
        val value = "my-service"
        val cfg = MeterProviderConfigImpl(clock, NoopSdkErrorHandler).apply {
            serviceName = value
        }.generateMetricsConfig(base)
        assertEquals(value, cfg.resource.attributes[ServiceAttributes.SERVICE_NAME])
    }

    @Test
    fun testServiceNamePrecedence() {
        val value = "custom"
        val cfg = MeterProviderConfigImpl(clock, NoopSdkErrorHandler).apply {
            resource(mapOf(ServiceAttributes.SERVICE_NAME to "res"))
            serviceName = value
        }.generateMetricsConfig(base)
        assertEquals(value, cfg.resource.attributes[ServiceAttributes.SERVICE_NAME])
    }
}
