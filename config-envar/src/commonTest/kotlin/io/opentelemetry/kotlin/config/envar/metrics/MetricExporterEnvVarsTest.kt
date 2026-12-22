package io.opentelemetry.kotlin.config.envar.metrics

import io.opentelemetry.kotlin.behavior.metrics.OtlpHttpMetricExporterBehavior
import io.opentelemetry.kotlin.behavior.metrics.PrometheusMetricExporterBehavior
import io.opentelemetry.kotlin.config.envar.Exporter
import io.opentelemetry.kotlin.config.envar.metrics.MetricExporterEnvVars.Companion.EXPORT_INTERVAL
import io.opentelemetry.kotlin.config.envar.metrics.MetricExporterEnvVars.Companion.EXPORT_TIMEOUT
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

    @Test
    fun listOfPushExportersCreatesOneReaderPerExporterInOrder() {
        val env = mapOf(METRICS_EXPORTER to " OTLP , console ", MAX_BATCH_SIZE to "100")

        val readers = assertNotNull(toBehavior(env))

        assertEquals(2, readers.size)
        val (otlp, console) = readers.map { assertNotNull(it.periodic) }
        assertEquals(OtlpHttpMetricExporterBehavior(), otlp.exporter?.http)
        assertNotNull(console.exporter?.console)
        assertEquals(listOf(100, 100), listOf(otlp.maxExportBatchSize, console.maxExportBatchSize))
    }

    @Test
    fun listCanMixPushAndPullExporters() {
        val env = mapOf(METRICS_EXPORTER to "prometheus,console")

        val readers = assertNotNull(toBehavior(env))

        assertEquals(2, readers.size)
        assertEquals(PrometheusMetricExporterBehavior(), readers[0].pull?.exporter?.prometheus)
        assertNotNull(readers[1].periodic?.exporter?.console)
    }

    @Test
    fun unknownNamesInListAreReportedOnceAndSkipped() {
        val warnings = mutableListOf<EnvVarReadWarning>()
        val env = mapOf(METRICS_EXPORTER to "console,unknown,other")

        val readers = assertNotNull(toBehavior(env, warnings))

        assertNotNull(readers.single().periodic?.exporter?.console)
        assertEquals(
            listOf(EnvVarReadWarning(METRICS_EXPORTER, "Unknown values 'unknown', 'other'; ignoring")),
            warnings,
        )
    }

    @Test
    fun duplicateNamesCreateASingleReader() {
        val env = mapOf(METRICS_EXPORTER to "console,CONSOLE")

        val readers = assertNotNull(toBehavior(env))

        assertNotNull(readers.single().periodic?.exporter?.console)
    }

    @Test
    fun noneIsIgnoredWhenListedWithImplementedExporters() {
        val env = mapOf(METRICS_EXPORTER to "none,console")

        val readers = assertNotNull(toBehavior(env))

        assertNotNull(readers.single().periodic?.exporter?.console)
    }

    @Test
    fun noneWithOnlyNonImplementedExportersDisablesExporters() {
        val env = mapOf(METRICS_EXPORTER to "none,logging", MAX_BATCH_SIZE to "10")

        val readers = toBehavior(env)

        assertEquals(emptyList(), readers)
    }

    @Test
    fun pushReadersUseConfiguredIntervalAndTimeout() {
        val env = mapOf(METRICS_EXPORTER to "otlp,console", EXPORT_INTERVAL to "5000", EXPORT_TIMEOUT to "1000")

        val readers = assertNotNull(toBehavior(env))

        assertEquals(2, readers.size)
        readers.map { assertNotNull(it.periodic) }.forEach { reader ->
            assertEquals(5000L, reader.interval)
            assertEquals(1000L, reader.timeout)
        }
    }

    @Test
    fun intervalAndTimeoutDoNotRequireExplicitExporterSelection() {
        listOf(EXPORT_INTERVAL, EXPORT_TIMEOUT).forEach { name ->
            val env = mapOf(name to "0")

            val reader = assertNotNull(toBehavior(env)?.single()?.periodic)

            val actual = when (name) {
                EXPORT_INTERVAL -> reader.interval
                else -> reader.timeout
            }
            assertEquals(0L, actual)
            assertNull(reader.exporter)
        }
    }

    @Test
    fun prometheusIgnoresIntervalAndTimeout() {
        val env = mapOf(METRICS_EXPORTER to "prometheus", EXPORT_INTERVAL to "5000", EXPORT_TIMEOUT to "1000")

        val reader = assertNotNull(toBehavior(env)?.single())

        assertNull(reader.periodic)
        assertNotNull(reader.pull)
    }

    @Test
    fun invalidIntervalAndTimeoutWarnWithoutDiscardingConsoleExporter() {
        listOf("-1", "invalid", "1.5").forEach { value ->
            val warnings = mutableListOf<EnvVarReadWarning>()
            val env = mapOf(METRICS_EXPORTER to "console", EXPORT_INTERVAL to value, EXPORT_TIMEOUT to value)

            val reader = assertNotNull(toBehavior(env, warnings)?.single()?.periodic)

            assertNull(reader.interval)
            assertNull(reader.timeout)
            assertNotNull(reader.exporter?.console)
            assertEquals(listOf(EXPORT_INTERVAL, EXPORT_TIMEOUT), warnings.map { it.name })
        }
    }

    @Test
    fun noneDisablesExportersEvenWithIntervalAndTimeout() {
        val env = mapOf(METRICS_EXPORTER to "none", EXPORT_INTERVAL to "5000", EXPORT_TIMEOUT to "1000")

        assertEquals(emptyList(), toBehavior(env))
    }

    private fun toBehavior(env: Map<String, String?>, warnings: MutableList<EnvVarReadWarning> = mutableListOf()) =
        MetricExporterEnvVars(reportingEnvVarReader(env::get, warnings::add)).toBehavior()
}
