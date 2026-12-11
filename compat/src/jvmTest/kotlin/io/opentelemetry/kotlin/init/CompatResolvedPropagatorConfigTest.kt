package io.opentelemetry.kotlin.init

import io.opentelemetry.kotlin.aliases.OtelJavaTextMapPropagator
import io.opentelemetry.kotlin.config.envar.reader.EnvVarReader
import io.opentelemetry.kotlin.propagation.FakeTextMapPropagator
import io.opentelemetry.kotlin.propagation.SdkGuardedTextMapPropagator
import io.opentelemetry.kotlin.propagation.TextMapPropagator
import io.opentelemetry.kotlin.propagation.toOtelJavaTextMapPropagator
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertSame

internal class CompatResolvedPropagatorConfigTest {

    private fun propagatorOf(
        propagators: String? = null,
        configure: CompatOpenTelemetryConfig.() -> Unit = {},
    ): TextMapPropagator {
        val cfg = CompatOpenTelemetryConfig().apply(configure)
        val env = mapOf("OTEL_PROPAGATORS" to propagators)
        val behavior = defaultCompatBehaviorReader(
            envVarReader = EnvVarReader(env::get),
            sdkErrorHandler = cfg.sdkErrorHandler,
        ).read(cfg.configFilePath, cfg::toBehavior)
        return cfg.createPropagator(behavior.propagator)
    }

    @Test
    fun unsetLayersUseJavaNoop() {
        assertSame(OtelJavaTextMapPropagator.noop(), propagatorOf().toOtelJavaTextMapPropagator())
    }

    @Test
    fun envPropagatorsAreAppliedWhenDslOmitsPropagator() {
        val propagator = propagatorOf(propagators = "tracecontext,baggage").toOtelJavaTextMapPropagator()
        assertEquals(listOf("traceparent", "tracestate", "baggage"), propagator.fields().toList())
    }

    @Test
    fun envNoneUsesJavaNoop() {
        assertSame(OtelJavaTextMapPropagator.noop(), propagatorOf(propagators = "none").toOtelJavaTextMapPropagator())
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
