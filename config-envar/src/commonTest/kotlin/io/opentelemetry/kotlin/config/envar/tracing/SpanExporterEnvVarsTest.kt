package io.opentelemetry.kotlin.config.envar.tracing

import io.opentelemetry.kotlin.behavior.ConsoleExporterBehavior
import io.opentelemetry.kotlin.behavior.tracing.OtlpHttpSpanExporterBehavior
import io.opentelemetry.kotlin.behavior.tracing.SpanExporterBehavior
import io.opentelemetry.kotlin.config.envar.Exporter
import io.opentelemetry.kotlin.config.envar.reader.EnvVarReadWarning
import io.opentelemetry.kotlin.config.envar.reader.reportingEnvVarReader
import kotlin.test.Test
import kotlin.test.assertEquals

class SpanExporterEnvVarsTest {
    private val unknownExporter = "not_an_exporter"

    @Test
    fun `should leave unset env vars unset`() {
        assertEquals(
            SpanExporterBehavior(),
            toBehavior { null }
        )
    }

    @Test
    fun `should map implemented exporters`() {
        var configs = mapOf(
            SpanExporterEnvVars.TRACES_EXPORTER to Exporter.CONSOLE.value
        )
        assertEquals(
            SpanExporterBehavior(console = ConsoleExporterBehavior()),
            toBehavior(configs::get),
        )

        configs = mapOf(
            SpanExporterEnvVars.TRACES_EXPORTER to Exporter.OTLP.value,
        )
        assertEquals(
            SpanExporterBehavior(http = OtlpHttpSpanExporterBehavior()),
            toBehavior(configs::get)
        )
    }

    @Test
    fun `should leave known non-implemented exporters unset`() {
        val exporters = listOf(Exporter.LOGGING, Exporter.NONE, Exporter.OTLP_STDOUT)
        exporters.forEach { exporter ->
            assertEquals(
                SpanExporterBehavior(),
                toBehavior(mapOf(SpanExporterEnvVars.TRACES_EXPORTER to exporter.value)::get),
                "<$exporter> should not configure a processor"
            )
        }
    }

    @Test
    fun `should leave unknown exporter unset`() {
        val configs = mapOf(SpanExporterEnvVars.TRACES_EXPORTER to unknownExporter)
        assertEquals(
            SpanExporterBehavior(),
            toBehavior(configs::get)
        )
    }

    @Test
    fun `should warn on unknown exporter`() {
        val configs = mapOf(SpanExporterEnvVars.TRACES_EXPORTER to unknownExporter)
        val warnings = mutableListOf<EnvVarReadWarning>()
        SpanExporterEnvVars(reportingEnvVarReader(configs::get, warnings::add)).toBehavior()
        assertEquals(1, warnings.size)
        assertEquals(SpanExporterEnvVars.TRACES_EXPORTER, warnings.single().name)
    }

    @Test
    fun `should ignore and warn on prometheus exporter`() {
        val configs = mapOf(SpanExporterEnvVars.TRACES_EXPORTER to Exporter.PROMETHEUS.value)
        val warnings = mutableListOf<EnvVarReadWarning>()

        val behavior = SpanExporterEnvVars(reportingEnvVarReader(configs::get, warnings::add)).toBehavior()

        assertEquals(SpanExporterBehavior(), behavior)
        assertEquals(listOf(SpanExporterEnvVars.TRACES_EXPORTER), warnings.map { it.name })
    }

    @Test
    fun `should not warn when exporter is unset`() {
        val warnings = mutableListOf<EnvVarReadWarning>()
        SpanExporterEnvVars(reportingEnvVarReader({ null }, warnings::add)).toBehavior()
        assertEquals(emptyList(), warnings)
    }

    @Test
    fun `should warn on unsupported exporters`() {
        listOf(Exporter.LOGGING, Exporter.OTLP_STDOUT).forEach { exporter ->
            val configs = mapOf(SpanExporterEnvVars.TRACES_EXPORTER to exporter.value)
            val warnings = mutableListOf<EnvVarReadWarning>()

            val behavior = SpanExporterEnvVars(reportingEnvVarReader(configs::get, warnings::add)).toBehavior()

            assertEquals(SpanExporterBehavior(), behavior)
            assertEquals(
                listOf(EnvVarReadWarning(SpanExporterEnvVars.TRACES_EXPORTER, "Unknown value '${exporter.value}'; ignoring")),
                warnings,
            )
        }
    }

    @Test
    fun `should keep console exporter and warn on logging in a list`() {
        val configs = mapOf(SpanExporterEnvVars.TRACES_EXPORTER to "logging,console")
        val warnings = mutableListOf<EnvVarReadWarning>()

        val behavior = SpanExporterEnvVars(reportingEnvVarReader(configs::get, warnings::add)).toBehavior()

        assertEquals(SpanExporterBehavior(console = ConsoleExporterBehavior()), behavior)
        assertEquals(
            listOf(EnvVarReadWarning(SpanExporterEnvVars.TRACES_EXPORTER, "Unknown value 'logging'; ignoring")),
            warnings,
        )
    }

    @Test
    fun `should not warn on none exporter`() {
        val configs = mapOf(SpanExporterEnvVars.TRACES_EXPORTER to Exporter.NONE.value)
        val warnings = mutableListOf<EnvVarReadWarning>()
        assertEquals(
            SpanExporterBehavior(),
            SpanExporterEnvVars(reportingEnvVarReader(configs::get, warnings::add)).toBehavior(),
        )
        assertEquals(emptyList(), warnings)
    }

    @Test
    fun `should map a comma-separated list of exporters`() {
        val configs = mapOf(SpanExporterEnvVars.TRACES_EXPORTER to " OTLP , console ")
        assertEquals(
            SpanExporterBehavior(console = ConsoleExporterBehavior(), http = OtlpHttpSpanExporterBehavior()),
            toBehavior(configs::get)
        )
    }

    @Test
    fun `should keep known exporters and warn once about unknown ones in a list`() {
        val configs = mapOf(SpanExporterEnvVars.TRACES_EXPORTER to "console,$unknownExporter,other,none")
        val warnings = mutableListOf<EnvVarReadWarning>()
        assertEquals(
            SpanExporterBehavior(console = ConsoleExporterBehavior()),
            SpanExporterEnvVars(reportingEnvVarReader(configs::get, warnings::add)).toBehavior(),
        )
        assertEquals(
            listOf(EnvVarReadWarning(SpanExporterEnvVars.TRACES_EXPORTER, "Unknown values '$unknownExporter', 'other'; ignoring")),
            warnings,
        )
    }

    private fun toBehavior(getEnvVar: (String) -> String?) =
        SpanExporterEnvVars(reportingEnvVarReader(getEnvVar)).toBehavior()
}
