package io.opentelemetry.kotlin.init

import io.opentelemetry.kotlin.assertHasSdkDefaultAttributes
import io.opentelemetry.kotlin.attributes.DEFAULT_ATTRIBUTE_LIMIT
import io.opentelemetry.kotlin.clock.FakeClock
import io.opentelemetry.kotlin.error.FakeSdkErrorHandler
import io.opentelemetry.kotlin.error.NoopSdkErrorHandler
import io.opentelemetry.kotlin.factory.ResourceFactoryImpl
import io.opentelemetry.kotlin.metrics.aggregation.Aggregation
import io.opentelemetry.kotlin.metrics.export.FakeMetricReader
import io.opentelemetry.kotlin.metrics.instrument.InstrumentKind
import io.opentelemetry.kotlin.metrics.view.AttributesProcessor
import io.opentelemetry.kotlin.resource.SdkMode
import io.opentelemetry.kotlin.resource.sdkDefaultResource
import io.opentelemetry.kotlin.sdkDefaultAttributes
import io.opentelemetry.kotlin.sdkDefaultSchemaUrl
import io.opentelemetry.kotlin.semconv.ServiceAttributes
import io.opentelemetry.kotlin.semconv.TelemetryAttributes
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertSame

internal class MeterProviderConfigImplTest {

    private val clock = FakeClock()
    private val base = ResourceFactoryImpl(NoopSdkErrorHandler).sdkDefaultResource(SdkMode.REGULAR)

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

    @Test
    fun testViewConfiguration() {
        val cfg = MeterProviderConfigImpl(clock, NoopSdkErrorHandler)
        val provider: MeterProviderConfigDsl = cfg
        val keys = mutableSetOf("http.route")

        provider.view {
            selector {
                name = "http.server.duration"
                kind = InstrumentKind.HISTOGRAM
                unit = "s"
                meterName = "server"
                meterVersion = "1.0"
                meterSchemaUrl = "https://example.com/schema"
            }
            stream {
                name = "request.duration"
                description = "Request duration"
                attributeKeys = keys
                aggregation = ViewAggregation.EXPLICIT_BUCKET_HISTOGRAM
                cardinalityLimit = 100
            }
        }
        keys.clear() // Verify that the View keeps its own copy of the keys.

        val view = cfg.generateMetricsConfig(base).views.single()
        assertEquals("http.server.duration", view.selector.name)
        assertEquals(InstrumentKind.HISTOGRAM, view.selector.kind)
        assertEquals("s", view.selector.unit)
        assertEquals("server", view.selector.meterName)
        assertEquals("1.0", view.selector.meterVersion)
        assertEquals("https://example.com/schema", view.selector.meterSchemaUrl)
        assertEquals("request.duration", view.name)
        assertEquals("Request duration", view.description)
        assertEquals(Aggregation.ExplicitBucketHistogram(), view.aggregation)
        assertEquals(AttributesProcessor.AllowList(setOf("http.route")), view.attributesProcessor)
        assertEquals(100, view.cardinalityLimit)
    }

    @Test
    fun testViewBlocksAreIndependent() {
        val cfg = MeterProviderConfigImpl(clock, NoopSdkErrorHandler)

        cfg.view {
            selector { name = "http.*" }
            selector { meterName = "server" }
            stream { attributeKeys = emptySet() }
            stream { aggregation = ViewAggregation.SUM }
        }
        cfg.view {}

        val views = cfg.generateMetricsConfig(base).views
        assertEquals(2, views.size)
        val (first, second) = views
        assertEquals("http.*", first.selector.name)
        assertEquals("server", first.selector.meterName)
        assertEquals(Aggregation.Sum, first.aggregation)
        assertEquals(AttributesProcessor.AllowList(emptySet()), first.attributesProcessor)
        assertNull(second.selector.name)
        assertNull(second.selector.meterName)
        assertNull(second.attributesProcessor)
        assertNull(second.aggregation)
    }

    @Test
    fun throwingViewIsReportedAndDoesNotPreventTheNextViewFromRegistering() {
        val handler = FakeSdkErrorHandler()
        val cfg = MeterProviderConfigImpl(clock, handler)
        val failure = IllegalStateException("View configuration failed")

        cfg.view {
            stream {
                name = "failed"
                throw failure
            }
        }
        cfg.view { stream { name = "registered" } }

        assertEquals(listOf("registered"), cfg.generateMetricsConfig(base).views.map { it.name })
        val error = handler.userCodeErrors.single()
        assertEquals("Failed to register a View", error.message)
        assertSame(failure, error.cause)
    }

    @Test
    fun testNoViewsByDefault() {
        val cfg = MeterProviderConfigImpl(clock, NoopSdkErrorHandler).generateMetricsConfig(base)
        assertEquals(emptyList(), cfg.views)
    }
}
