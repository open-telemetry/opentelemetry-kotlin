package io.opentelemetry.kotlin.init

import io.opentelemetry.kotlin.SdkBuildKonfig
import io.opentelemetry.kotlin.behavior.BehaviorResolverImpl
import io.opentelemetry.kotlin.behavior.OpenTelemetryBehavior
import io.opentelemetry.kotlin.behavior.ResourceBehavior
import io.opentelemetry.kotlin.clock.FakeClock
import io.opentelemetry.kotlin.error.FakeSdkErrorHandler
import io.opentelemetry.kotlin.error.setProcessSdkErrorHandler
import io.opentelemetry.kotlin.resource.FakeResourceDetector
import io.opentelemetry.kotlin.resource.SDK_DEFAULT_SERVICE_NAME
import io.opentelemetry.kotlin.resource.SDK_MODE
import io.opentelemetry.kotlin.resource.SdkMode
import io.opentelemetry.kotlin.semconv.SemconvBuildKonfig
import io.opentelemetry.kotlin.semconv.ServiceAttributes
import io.opentelemetry.kotlin.semconv.TelemetryAttributes
import org.junit.After
import org.junit.Before
import org.junit.Test
import kotlin.test.assertEquals

internal class CompatResourceDetectionConfigTest {

    private val clock = FakeClock()
    private val testKey = "test.key"

    @Before
    fun setUp() {
        setProcessSdkErrorHandler(null)
    }

    @After
    fun tearDown() {
        setProcessSdkErrorHandler(null)
    }

    @Test
    fun `sdk defaults are present without any configuration`() {
        val resource = baseResource(CompatOpenTelemetryConfig())
        assertEquals("opentelemetry", resource.attributes[TelemetryAttributes.TELEMETRY_SDK_NAME])
        assertEquals("kotlin", resource.attributes[TelemetryAttributes.TELEMETRY_SDK_LANGUAGE])
        assertEquals(SdkBuildKonfig.SDK_VERSION, resource.attributes[TelemetryAttributes.TELEMETRY_SDK_VERSION])
        assertEquals(SDK_DEFAULT_SERVICE_NAME, resource.attributes[ServiceAttributes.SERVICE_NAME])
        assertEquals(SdkMode.COMPAT.attributeValue, resource.attributes[SDK_MODE])
        assertEquals(SemconvBuildKonfig.SCHEMA_URL, resource.schemaUrl)
    }

    @Test
    fun `detected and explicit attributes override sdk defaults`() {
        val cfg = CompatOpenTelemetryConfig()
        cfg.resourceDetection {
            detector(FakeResourceDetector(attributes = mapOf(ServiceAttributes.SERVICE_NAME to "detected")))
        }
        cfg.resource(mapOf(TelemetryAttributes.TELEMETRY_SDK_NAME to "custom-sdk"))

        val resource = baseResource(cfg)
        assertEquals("detected", resource.attributes[ServiceAttributes.SERVICE_NAME])
        assertEquals("custom-sdk", resource.attributes[TelemetryAttributes.TELEMETRY_SDK_NAME])
        assertEquals("kotlin", resource.attributes[TelemetryAttributes.TELEMETRY_SDK_LANGUAGE])
    }

    @Test
    fun `resource map values keep their types`() {
        val cfg = CompatOpenTelemetryConfig()
        cfg.resource(mapOf("d" to 1.0, "i" to 1, "dl" to listOf(1.0)))

        val attrs = baseResource(cfg).attributes
        assertEquals(1.0, attrs["d"])
        assertEquals(1L, attrs["i"])
        assertEquals(listOf(1.0), attrs["dl"])
    }

    @Test
    fun `explicit schema url overrides sdk default`() {
        val cfg = CompatOpenTelemetryConfig()
        cfg.resource("https://example.com/schema") { }
        assertEquals("https://example.com/schema", baseResource(cfg).schemaUrl)
    }

    @Test
    fun `detected attributes reach the global resource`() {
        val cfg = CompatOpenTelemetryConfig()
        cfg.resourceDetection {
            detector(FakeResourceDetector(attributes = mapOf(testKey to "detected")))
        }

        assertEquals("detected", baseResource(cfg).attributes[testKey])
    }

    @Test
    fun `resolved behavior resource overrides detected attributes`() {
        val cfg = CompatOpenTelemetryConfig()
        cfg.resourceDetection {
            detector(FakeResourceDetector(attributes = mapOf(testKey to "detected")))
        }
        val behavior = OpenTelemetryBehavior(
            resource = ResourceBehavior(attributes = mapOf(testKey to "configured")),
        )

        val resource = CompatSdkConfigFactory(cfg, behavior, clock).baseResource

        assertEquals("configured", resource.attributes[testKey])
    }

    @Test
    fun `dsl service name attribute overrides environment service name`() {
        val cfg = CompatOpenTelemetryConfig().apply {
            resource(mapOf(ServiceAttributes.SERVICE_NAME to "dsl-service"))
        }
        val behavior = BehaviorResolverImpl().resolve(
            envars = OpenTelemetryBehavior(
                resource = ResourceBehavior(serviceName = "environment-service"),
            ),
            declarativeFile = null,
            dsl = cfg.toBehavior(),
        )

        val resource = CompatSdkConfigFactory(cfg, behavior, clock).baseResource

        assertEquals("dsl-service", resource.attributes[ServiceAttributes.SERVICE_NAME])
    }

    @Test
    fun `later detector wins on conflict`() {
        val cfg = CompatOpenTelemetryConfig()
        cfg.resourceDetection {
            detector(FakeResourceDetector(name = "first", attributes = mapOf(testKey to "a")))
            detector(FakeResourceDetector(name = "second", attributes = mapOf(testKey to "b")))
        }

        assertEquals("b", baseResource(cfg).attributes[testKey])
    }

    @Test
    fun `explicit config overrides detected attributes`() {
        val cfg = CompatOpenTelemetryConfig()
        cfg.resourceDetection {
            detector(
                FakeResourceDetector(
                    attributes = mapOf(
                        testKey to "detected",
                        ServiceAttributes.SERVICE_NAME to "detected",
                    ),
                )
            )
        }
        cfg.resource(mapOf(testKey to "explicit"))
        cfg.serviceName = "explicit"

        val resource = baseResource(cfg)
        assertEquals("explicit", resource.attributes[testKey])
        assertEquals("explicit", resource.attributes[ServiceAttributes.SERVICE_NAME])
    }

    @Test
    fun `throwing detector is reported and skipped`() {
        val handler = FakeSdkErrorHandler()
        val cfg = CompatOpenTelemetryConfig()
        cfg.errorHandler(handler)
        cfg.resourceDetection {
            detector(FakeResourceDetector(name = "broken", error = IllegalStateException("boom")))
            detector(FakeResourceDetector(name = "working", attributes = mapOf(testKey to "detected")))
        }

        assertEquals("detected", baseResource(cfg).attributes[testKey])
        assertEquals("Resource detector 'broken' failed", handler.userCodeErrors.single().message)
    }

    @Test
    fun `detector with throwing name is reported and skipped`() {
        val handler = FakeSdkErrorHandler()
        val cfg = CompatOpenTelemetryConfig()
        cfg.errorHandler(handler)
        cfg.resourceDetection {
            detector(FakeResourceDetector(name = "working", attributes = mapOf(testKey to "detected")))
            detector(FakeResourceDetector(attributes = mapOf(testKey to "broken"), nameError = IllegalStateException("boom")))
        }

        assertEquals("detected", baseResource(cfg).attributes[testKey])
        assertEquals("Failed to read resource detector name, skipping detector", handler.userCodeErrors.single().message)
    }

    private fun baseResource(cfg: CompatOpenTelemetryConfig) =
        CompatSdkConfigFactory(cfg, cfg.toBehavior(), clock).baseResource
}
