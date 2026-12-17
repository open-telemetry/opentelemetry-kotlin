package io.opentelemetry.kotlin

import io.opentelemetry.kotlin.behavior.OpenTelemetryBehavior
import io.opentelemetry.kotlin.config.DeclarativeBehaviorReader
import io.opentelemetry.kotlin.framework.SdkTracker
import io.opentelemetry.kotlin.propagation.FakeTextMapPropagator
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotSame
import kotlin.test.assertSame

@OptIn(ExperimentalApi::class)
internal class CreateOpenTelemetryDisabledTest {

    private val sdks = SdkTracker()

    @AfterTest
    fun tearDown() = sdks.shutdownAll()

    @Test
    fun `disabled behavior creates the noop SDK`() {
        val api = createOpenTelemetry {
            configFile(DeclarativeBehaviorReader { OpenTelemetryBehavior(disabled = true) }, "otel.yaml")
        }

        assertSame(NoopOpenTelemetrySdk, api)
    }

    @Test
    fun `enabled behavior creates the SDK implementation`() {
        val api = createOpenTelemetry {
            configFile(DeclarativeBehaviorReader { OpenTelemetryBehavior(disabled = false) }, "otel.yaml")
        }.also(sdks::track)

        assertNotSame(NoopOpenTelemetrySdk, api)
    }

    @Test
    fun `disabled via the DSL creates the noop SDK`() {
        val api = createOpenTelemetry {
            disabled(true)
        }
        assertSame(NoopOpenTelemetrySdk, api)
    }

    @Test
    fun `disabled SDK keeps the configured propagator`() {
        val api = createOpenTelemetry {
            disabled(true)
            propagator { FakeTextMapPropagator(fields = listOf("traceparent")) }
        }

        assertEquals(listOf("traceparent"), api.propagator.fields().toList())
        assertSame(NoopOpenTelemetrySdk.tracerProvider, api.tracerProvider)
        assertSame(NoopOpenTelemetrySdk.loggerProvider, api.loggerProvider)
        assertSame(NoopOpenTelemetrySdk.meterProvider, api.meterProvider)
    }

    @Test
    fun `DSL takes precedence over the config file for disabled`() {
        val api = createOpenTelemetry {
            configFile(DeclarativeBehaviorReader { OpenTelemetryBehavior(disabled = true) }, "otel.yaml")
            disabled(false)
        }.also(sdks::track)

        assertNotSame(NoopOpenTelemetrySdk, api)
    }
}
