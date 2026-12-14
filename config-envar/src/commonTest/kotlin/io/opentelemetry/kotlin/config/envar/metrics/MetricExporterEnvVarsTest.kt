package io.opentelemetry.kotlin.config.envar.metrics

import io.opentelemetry.kotlin.behavior.metrics.OtlpHttpMetricExporterBehavior
import io.opentelemetry.kotlin.behavior.metrics.PrometheusMetricExporterBehavior
import io.opentelemetry.kotlin.config.envar.Exporter
import io.opentelemetry.kotlin.config.envar.metrics.MetricExporterEnvVars.Companion.MAX_BATCH_SIZE
import io.opentelemetry.kotlin.config.envar.metrics.MetricExporterEnvVars.Companion.METRICS_EXPORTER
import io.opentelemetry.kotlin.config.envar.reader.EnvVarReadWarning
import io.opentelemetry.kotlin.config.envar.reader.reportingEnvVarReader
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

internal class MetricExporterEnvVarsTest {
    @Test
    fun onlyUnknownExporterWarnsWhenNoExporterCanBeSelected() {
        listOf(null, "", " ", Exporter.LOGGING.value, "LoGgInG", Exporter.OTLP_STDOUT.value, "unknown").forEach { name ->
            val warnings = mutableListOf<EnvVarReadWarning>()
            val env = mapOf(METRICS_EXPORTER to name)
            val expectedWarnings = if (name == "unknown") {
                listOf(METRICS_EXPORTER)
            } else {
                emptyList()
            }

            val readers = toBehavior(env, warnings)

            assertNull(readers)
            assertEquals(expectedWarnings, warnings.map { it.name })
        }
    }

    @Test
    fun otlpSelectionUsesSignalSpecificSettingsCaseInsensitively() {
        val env = mapOf(
            METRICS_EXPORTER to Exporter.OTLP.name,
            OtlpHttpMetricExporterEnvVars.OTLP_METRICS_TIMEOUT to "20",
        )

        val readers = toBehavior(env)

        val reader = assertNotNull(readers?.single())
        assertEquals(OtlpHttpMetricExporterBehavior(timeout = 20), reader.periodic?.exporter?.http)
        assertNull(reader.pull)
    }

    @Test
    fun prometheusUsesPullReaderWithoutPeriodicBatchSettings() {
        val env = mapOf(METRICS_EXPORTER to "PrOmEtHeUs", MAX_BATCH_SIZE to "10")

        val readers = toBehavior(env)

        val reader = assertNotNull(readers?.single())
        assertNull(reader.periodic)
        assertEquals(PrometheusMetricExporterBehavior(), reader.pull?.exporter?.prometheus)
    }

    @Test
    fun noneExplicitlyDisablesExportersEvenWithBatchSize() {
        val env = mapOf(METRICS_EXPORTER to "NoNe", MAX_BATCH_SIZE to "10")

        val readers = toBehavior(env)

        assertEquals(emptyList(), readers)
    }

    @Test
    fun batchSizeDoesNotRequireExplicitExporterSelection() {
        listOf("1", Int.MAX_VALUE.toString()).forEach { size ->
            val env = mapOf(MAX_BATCH_SIZE to size)

            val readers = toBehavior(env)

            val reader = assertNotNull(readers?.single()?.periodic)
            assertEquals(size.toInt(), reader.maxExportBatchSize)
            assertNull(reader.exporter)
        }
    }

    @Test
    fun pushExportersRetainConfiguredBatchSize() {
        listOf(Exporter.OTLP, Exporter.CONSOLE).forEach { exporter ->
            val env = mapOf(METRICS_EXPORTER to exporter.value, MAX_BATCH_SIZE to "100")

            val readers = toBehavior(env)

            val reader = assertNotNull(readers?.single()?.periodic)
            assertEquals(100, reader.maxExportBatchSize)
            assertNotNull(reader.exporter)
        }
    }

    @Test
    fun invalidBatchSizesWarnWithoutDiscardingConsoleExporter() {
        listOf("0", "-1", "invalid", "1.5", "2147483648").forEach { size ->
            val warnings = mutableListOf<EnvVarReadWarning>()
            val env = mapOf(METRICS_EXPORTER to Exporter.CONSOLE.value, MAX_BATCH_SIZE to size)

            val readers = toBehavior(env, warnings)

            val reader = assertNotNull(readers?.single()?.periodic)
            assertNull(reader.maxExportBatchSize)
            assertNotNull(reader.exporter?.console)
            assertEquals(listOf(MAX_BATCH_SIZE), warnings.map { it.name })
        }
    }

    private fun toBehavior(env: Map<String, String?>, warnings: MutableList<EnvVarReadWarning> = mutableListOf()) =
        MetricExporterEnvVars(reportingEnvVarReader(env::get, warnings::add)).toBehavior()
}
