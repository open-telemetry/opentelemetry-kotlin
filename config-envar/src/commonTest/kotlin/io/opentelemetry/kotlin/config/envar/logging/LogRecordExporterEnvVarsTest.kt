package io.opentelemetry.kotlin.config.envar.logging

import io.opentelemetry.kotlin.behavior.ConsoleExporterBehavior
import io.opentelemetry.kotlin.behavior.logging.LogRecordExporterBehavior
import io.opentelemetry.kotlin.behavior.logging.OtlpHttpLogsExporterBehavior
import io.opentelemetry.kotlin.config.envar.Exporter
import io.opentelemetry.kotlin.config.envar.reader.EnvVarReadWarning
import io.opentelemetry.kotlin.config.envar.reader.reportingEnvVarReader
import kotlin.test.Test
import kotlin.test.assertEquals

internal class LogRecordExporterEnvVarsTest {
    private val unknownExporter = "not_an_exporter"

    @Test
    fun `should map implemented exporters`() {
        var configs = mapOf(
            LogRecordExporterEnvVars.LOGS_EXPORTER to Exporter.CONSOLE.value,
        )
        assertEquals(
            LogRecordExporterBehavior(console = ConsoleExporterBehavior()),
            toBehavior(configs::get),
        )
        configs = mapOf(
            LogRecordExporterEnvVars.LOGS_EXPORTER to Exporter.OTLP.value,
            OtlpHttpLogRecordExporterEnvVars.OTLP_LOGS_ENDPOINT to "http://localhost:4318/v1/logs"
        )
        assertEquals(
            LogRecordExporterBehavior(http = OtlpHttpLogsExporterBehavior(signalEndpoint = "http://localhost:4318/v1/logs")),
            toBehavior(configs::get),
        )
    }

    @Test
    fun `should leave known non-implemented exporters unset`() {
        val exporters =
            listOf(Exporter.LOGGING, Exporter.NONE, Exporter.OTLP_STDOUT)
        exporters.forEach { exporter ->
            assertEquals(
                LogRecordExporterBehavior(),
                toBehavior(mapOf(LogRecordExporterEnvVars.LOGS_EXPORTER to exporter.value)::get),
                "<$exporter> should not configure a processor"
            )
        }
    }

    @Test
    fun `should leave unknown exporter unset`() {
        val configs = mapOf(LogRecordExporterEnvVars.LOGS_EXPORTER to unknownExporter)
        assertEquals(
            LogRecordExporterBehavior(),
            toBehavior(configs::get)
        )
    }

    @Test
    fun `should warn on unknown exporter`() {
        val configs = mapOf(LogRecordExporterEnvVars.LOGS_EXPORTER to unknownExporter)
        val warnings = mutableListOf<EnvVarReadWarning>()
        LogRecordExporterEnvVars(reportingEnvVarReader(configs::get, warnings::add)).toBehavior()
        assertEquals(1, warnings.size)
        assertEquals(LogRecordExporterEnvVars.LOGS_EXPORTER, warnings.single().name)
    }

    @Test
    fun `should ignore and warn on prometheus exporter`() {
        val configs = mapOf(LogRecordExporterEnvVars.LOGS_EXPORTER to Exporter.PROMETHEUS.value)
        val warnings = mutableListOf<EnvVarReadWarning>()

        val behavior = LogRecordExporterEnvVars(reportingEnvVarReader(configs::get, warnings::add)).toBehavior()

        assertEquals(LogRecordExporterBehavior(), behavior)
        assertEquals(listOf(LogRecordExporterEnvVars.LOGS_EXPORTER), warnings.map { it.name })
    }

    @Test
    fun `should not warn when exporter is unset`() {
        val warnings = mutableListOf<EnvVarReadWarning>()
        LogRecordExporterEnvVars(reportingEnvVarReader({ null }, warnings::add)).toBehavior()
        assertEquals(emptyList(), warnings)
    }

    @Test
    fun `should warn on unsupported exporters`() {
        listOf(Exporter.LOGGING, Exporter.OTLP_STDOUT).forEach { exporter ->
            val configs = mapOf(LogRecordExporterEnvVars.LOGS_EXPORTER to exporter.value)
            val warnings = mutableListOf<EnvVarReadWarning>()

            val behavior = LogRecordExporterEnvVars(reportingEnvVarReader(configs::get, warnings::add)).toBehavior()

            assertEquals(LogRecordExporterBehavior(), behavior)
            assertEquals(
                listOf(EnvVarReadWarning(LogRecordExporterEnvVars.LOGS_EXPORTER, "Unknown value '${exporter.value}'; ignoring")),
                warnings,
            )
        }
    }

    @Test
    fun `should keep console exporter and warn on logging in a list`() {
        val configs = mapOf(LogRecordExporterEnvVars.LOGS_EXPORTER to "logging,console")
        val warnings = mutableListOf<EnvVarReadWarning>()

        val behavior = LogRecordExporterEnvVars(reportingEnvVarReader(configs::get, warnings::add)).toBehavior()

        assertEquals(LogRecordExporterBehavior(console = ConsoleExporterBehavior()), behavior)
        assertEquals(
            listOf(EnvVarReadWarning(LogRecordExporterEnvVars.LOGS_EXPORTER, "Unknown value 'logging'; ignoring")),
            warnings,
        )
    }

    @Test
    fun `should not warn on none exporter`() {
        val configs = mapOf(LogRecordExporterEnvVars.LOGS_EXPORTER to Exporter.NONE.value)
        val warnings = mutableListOf<EnvVarReadWarning>()
        assertEquals(
            LogRecordExporterBehavior(),
            LogRecordExporterEnvVars(reportingEnvVarReader(configs::get, warnings::add)).toBehavior(),
        )
        assertEquals(emptyList(), warnings)
    }

    @Test
    fun `should map a comma-separated list of exporters`() {
        val configs = mapOf(LogRecordExporterEnvVars.LOGS_EXPORTER to "otlp,console,$unknownExporter")
        val warnings = mutableListOf<EnvVarReadWarning>()
        assertEquals(
            LogRecordExporterBehavior(console = ConsoleExporterBehavior(), http = OtlpHttpLogsExporterBehavior()),
            LogRecordExporterEnvVars(reportingEnvVarReader(configs::get, warnings::add)).toBehavior(),
        )
        assertEquals(LogRecordExporterEnvVars.LOGS_EXPORTER, warnings.single().name)
    }

    private fun toBehavior(getEnvVar: (String) -> String?) =
        LogRecordExporterEnvVars(
            reportingEnvVarReader(getEnvVar),
        ).toBehavior()
}
