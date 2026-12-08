package io.opentelemetry.kotlin.init

import io.opentelemetry.kotlin.config.envar.reader.EnvVarReader
import io.opentelemetry.kotlin.propagation.FakeTextMapPropagator
import io.opentelemetry.kotlin.propagation.SdkGuardedTextMapPropagator
import io.opentelemetry.kotlin.propagation.TextMapPropagator
import io.opentelemetry.kotlin.propagation.toTextMapPropagator
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertSame

internal class ResolvedPropagatorConfigTest {

    private fun propagatorOf(
        propagators: String? = null,
        configure: OpenTelemetryConfigImpl.() -> Unit = {},
    ): TextMapPropagator {
        val cfg = OpenTelemetryConfigImpl().apply(configure)
        val env = mapOf("OTEL_PROPAGATORS" to propagators)
        val behavior = defaultBehaviorReader(
            envVarReader = EnvVarReader(env::get),
            sdkErrorHandler = cfg.sdkErrorHandler,
        ).read(cfg.configFilePath, cfg::toBehavior)
        return behavior.propagator.toTextMapPropagator(cfg.sdkErrorHandler)
    }

    @Test
    fun unsetLayersUseNoop() {
        assertSame(TextMapPropagator.noop, propagatorOf())
    }

    @Test
    fun envPropagatorsAreAppliedWhenDslOmitsPropagator() {
        val propagator = propagatorOf(propagators = "tracecontext,baggage")
        assertEquals(listOf("traceparent", "tracestate", "baggage"), propagator.fields().toList())
    }

    @Test
    fun envNoneUsesNoop() {
        assertSame(TextMapPropagator.noop, propagatorOf(propagators = "none"))
    }

    @Test
    fun dslPropagatorTakesPrecedenceOverEnv() {
        val custom = FakeTextMapPropagator()
        val propagator = propagatorOf(propagators = "tracecontext") {
            propagator { custom }
        }
        assertSame(custom, assertIs<SdkGuardedTextMapPropagator>(propagator).delegate)
    }
}
