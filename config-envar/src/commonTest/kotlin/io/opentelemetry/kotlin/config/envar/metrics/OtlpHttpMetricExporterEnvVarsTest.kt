package io.opentelemetry.kotlin.config.envar.metrics

import io.opentelemetry.kotlin.behavior.metrics.OtlpHttpMetricExporterBehavior
import io.opentelemetry.kotlin.config.envar.OpenTelemetryEnvVars
import io.opentelemetry.kotlin.config.envar.metrics.OtlpHttpMetricExporterEnvVars.Companion.OTLP_METRICS_ENDPOINT
import io.opentelemetry.kotlin.config.envar.metrics.OtlpHttpMetricExporterEnvVars.Companion.OTLP_METRICS_HEADERS
import io.opentelemetry.kotlin.config.envar.metrics.OtlpHttpMetricExporterEnvVars.Companion.OTLP_METRICS_TIMEOUT
import io.opentelemetry.kotlin.config.envar.reader.EnvVarReadWarning
import io.opentelemetry.kotlin.config.envar.reader.reportingEnvVarReader
import kotlin.test.Test
import kotlin.test.assertEquals

internal class OtlpHttpMetricExporterEnvVarsTest {
    @Test
    fun signalSettingsOverrideGlobalTimeoutAndHeaders() {
        val global = mapOf(
            OpenTelemetryEnvVars.OTLP_ENDPOINT to "https://collector.example",
            OpenTelemetryEnvVars.OTLP_TIMEOUT to "1000",
            OpenTelemetryEnvVars.OTLP_HEADERS to "token=global,global-only=value",
        )
        val signal = global + mapOf(
            OTLP_METRICS_ENDPOINT to "https://metrics.example/custom",
            OTLP_METRICS_TIMEOUT to "0",
            OTLP_METRICS_HEADERS to "token=signal%20value",
        )

        val globalExporter = toBehavior(global)
        val exporter = toBehavior(signal)

        assertEquals("https://collector.example", globalExporter.endpoint)
        assertEquals(1000L, globalExporter.timeout)
        assertEquals(mapOf("token" to "global", "global-only" to "value"), globalExporter.headers)
        assertEquals("https://collector.example", exporter.endpoint)
        assertEquals("https://metrics.example/custom", exporter.signalEndpoint)
        assertEquals(0L, exporter.timeout)
        assertEquals(mapOf("token" to "signal value"), exporter.headers)
    }

    @Test
    fun invalidTimeoutWarnsAndFallsBackToGlobal() {
        listOf("-1", "invalid", "9223372036854775808").forEach { timeout ->
            val warnings = mutableListOf<EnvVarReadWarning>()
            val env = mapOf(OTLP_METRICS_TIMEOUT to timeout, OpenTelemetryEnvVars.OTLP_TIMEOUT to "1000")

            val behavior = toBehavior(env, warnings)

            assertEquals(1000L, behavior.timeout)
            assertEquals(listOf(OTLP_METRICS_TIMEOUT), warnings.map { it.name })
        }
    }

    @Test
    fun unsetSettingsLeaveEveryFieldUnset() {
        val env = emptyMap<String, String>()

        val behavior = toBehavior(env)

        assertEquals(OtlpHttpMetricExporterBehavior(), behavior)
    }

    @Test
    fun blankSignalValuesFallBackToGlobalSettings() {
        listOf("", " ").forEach { blank ->
            val warnings = mutableListOf<EnvVarReadWarning>()
            val env = mapOf(
                OpenTelemetryEnvVars.OTLP_TIMEOUT to "1000",
                OpenTelemetryEnvVars.OTLP_HEADERS to "token=global",
                OTLP_METRICS_TIMEOUT to blank,
                OTLP_METRICS_HEADERS to blank,
            )

            val behavior = toBehavior(env, warnings)

            assertEquals(
                OtlpHttpMetricExporterBehavior(timeout = 1000, headers = mapOf("token" to "global")),
                behavior,
            )
            assertEquals(emptyList(), warnings)
        }
    }

    @Test
    fun signalOnlySettingsPreserveEndpointAndSkipMalformedHeaders() {
        val env = mapOf(
            OTLP_METRICS_ENDPOINT to "https://metrics.example/custom/",
            OTLP_METRICS_HEADERS to "key=value%20one,malformed,other=value=two",
        )

        val behavior = toBehavior(env)

        assertEquals(
            OtlpHttpMetricExporterBehavior(
                signalEndpoint = "https://metrics.example/custom/",
                headers = mapOf("key" to "value one", "other" to "value=two"),
            ),
            behavior,
        )
    }

    private fun toBehavior(env: Map<String, String>, warnings: MutableList<EnvVarReadWarning> = mutableListOf()) =
        OtlpHttpMetricExporterEnvVars(reportingEnvVarReader(env::get, warnings::add)).toBehavior()
}
