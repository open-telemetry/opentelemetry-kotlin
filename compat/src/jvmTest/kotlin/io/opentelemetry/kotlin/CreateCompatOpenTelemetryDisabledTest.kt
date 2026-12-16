package io.opentelemetry.kotlin

import io.opentelemetry.kotlin.behavior.OpenTelemetryBehavior
import io.opentelemetry.kotlin.config.DeclarativeBehaviorReader
import io.opentelemetry.kotlin.propagation.FakeTextMapPropagator
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotSame
import kotlin.test.assertSame

@OptIn(ExperimentalApi::class)
internal class CreateCompatOpenTelemetryDisabledTest {

    @Test
    fun `disabled behavior creates the noop SDK`() {
        val api = createCompatOpenTelemetry {
            configFile(DeclarativeBehaviorReader { OpenTelemetryBehavior(disabled = true) }, "otel.yaml")
        }

        assertSame(NoopOpenTelemetrySdk, api)
    }

    @Test
    fun `enabled behavior creates the compat SDK implementation`() = runTest {
        val api = createCompatOpenTelemetry {
            configFile(DeclarativeBehaviorReader { OpenTelemetryBehavior(disabled = false) }, "otel.yaml")
        }
        assertNotSame(NoopOpenTelemetrySdk, api)
        api.shutdown()
    }

    @Test
    fun `disabled via the DSL creates the noop SDK`() {
        val api = createCompatOpenTelemetry {
            disabled(true)
        }
        assertSame(NoopOpenTelemetrySdk, api)
    }

    @Test
    fun `disabled SDK keeps the configured propagator`() {
        val api = createCompatOpenTelemetry {
            disabled(true)
            propagator { FakeTextMapPropagator(fields = listOf("traceparent")) }
        }

        assertEquals(listOf("traceparent"), api.propagator.fields().toList())
        assertSame(NoopOpenTelemetrySdk.tracerProvider, api.tracerProvider)
        assertSame(NoopOpenTelemetrySdk.loggerProvider, api.loggerProvider)
        assertSame(NoopOpenTelemetrySdk.meterProvider, api.meterProvider)
    }

    @Test
    fun `DSL takes precedence over the config file for disabled`() = runTest {
        val api = createCompatOpenTelemetry {
            configFile(DeclarativeBehaviorReader { OpenTelemetryBehavior(disabled = true) }, "otel.yaml")
            disabled(false)
        }

        assertNotSame(NoopOpenTelemetrySdk, api)
        api.shutdown()
    }
}
