package io.opentelemetry.kotlin.config.envar.metrics

import io.opentelemetry.kotlin.behavior.metrics.ExemplarFilter
import io.opentelemetry.kotlin.config.envar.metrics.MeterProviderEnvVars.Companion.EXEMPLAR_FILTER
import io.opentelemetry.kotlin.config.envar.metrics.MetricExporterEnvVars.Companion.MAX_BATCH_SIZE
import io.opentelemetry.kotlin.config.envar.metrics.MetricExporterEnvVars.Companion.METRICS_EXPORTER
import io.opentelemetry.kotlin.config.envar.reader.EnvVarReadWarning
import io.opentelemetry.kotlin.config.envar.reader.reportingEnvVarReader
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

internal class MeterProviderEnvVarsTest {
    @Test
    fun readsEveryExemplarFilterCaseInsensitively() {
        ExemplarFilter.entries.forEach { filter ->
            val lowercase = mapOf(EXEMPLAR_FILTER to filter.name.lowercase())
            val uppercase = mapOf(EXEMPLAR_FILTER to filter.name)

            val fromLowercase = toBehavior(lowercase)
            val fromUppercase = toBehavior(uppercase)

            assertEquals(filter, fromLowercase.exemplarFilter)
            assertEquals(filter, fromUppercase.exemplarFilter)
        }
    }

    @Test
    fun unknownEnumsWarnAndPreserveIndependentBatchSize() {
        val warnings = mutableListOf<EnvVarReadWarning>()
        val env = mapOf(METRICS_EXPORTER to "unknown", EXEMPLAR_FILTER to "unknown", MAX_BATCH_SIZE to "10")

        val behavior = toBehavior(env, warnings)

        assertNull(behavior.exemplarFilter)
        assertNull(behavior.readers?.single()?.periodic?.exporter)
        assertEquals(10, behavior.readers?.single()?.periodic?.maxExportBatchSize)
        assertEquals(listOf(METRICS_EXPORTER, EXEMPLAR_FILTER), warnings.map { it.name })
    }

    private fun toBehavior(env: Map<String, String>, warnings: MutableList<EnvVarReadWarning> = mutableListOf()) =
        MeterProviderEnvVars(reportingEnvVarReader(env::get, warnings::add)).toBehavior()
}
