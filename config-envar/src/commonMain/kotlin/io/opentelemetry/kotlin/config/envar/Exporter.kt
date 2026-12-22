package io.opentelemetry.kotlin.config.envar

import io.opentelemetry.kotlin.ExperimentalApi
import io.opentelemetry.kotlin.config.envar.reader.EnvVarReadResult
import io.opentelemetry.kotlin.config.envar.reader.EnvVarReadResult.Invalid
import io.opentelemetry.kotlin.config.envar.reader.EnvVarReadResult.Value
import io.opentelemetry.kotlin.config.envar.reader.EnvVarReadWarning

enum class Exporter(val value: String) {
    CONSOLE("console"),
    OTLP("otlp"),
    PROMETHEUS("prometheus"),
    LOGGING("logging"),
    NONE("none"),
    OTLP_STDOUT("otlp/stdout");

    companion object {
        fun fromValue(value: String): Exporter? = Exporter.entries.find { it.value == value }
    }
}

private val UNSUPPORTED_EXPORTERS = setOf(Exporter.LOGGING, Exporter.OTLP_STDOUT)

/**
 * Parses the names of an exporter-selection variable such as `OTEL_TRACES_EXPORTER`, a comma-separated list
 * split by [io.opentelemetry.kotlin.config.envar.reader.ReportingEnvVarReader.readStringListAndTransform].
 * Unknown names, unsupported exporters (`logging`, `otlp/stdout`), and any in [notForThisSignal] such as
 * `prometheus` for traces, are dropped with a warning; the variable is invalid only when no name is usable.
 *
 * https://opentelemetry.io/docs/specs/otel/configuration/sdk-environment-variables/#exporter-selection
 */
@OptIn(ExperimentalApi::class)
internal fun parseExporters(
    envVar: String,
    values: List<String>,
    notForThisSignal: Set<Exporter> = emptySet(),
): EnvVarReadResult<Set<Exporter>> {
    val exporters = mutableSetOf<Exporter>()
    val unknown = mutableListOf<String>()
    for (name in values.map(String::lowercase)) {
        val exporter = Exporter.fromValue(name)?.takeIf { it !in notForThisSignal && it !in UNSUPPORTED_EXPORTERS }
        if (exporter != null) {
            exporters += exporter
        } else {
            unknown += name
        }
    }
    val warning = when (unknown.size) {
        0 -> null
        1 -> EnvVarReadWarning(envVar, "Unknown value '${unknown.single()}'; ignoring")
        else -> EnvVarReadWarning(envVar, "Unknown values ${unknown.joinToString { "'$it'" }}; ignoring")
    }
    return when {
        exporters.isEmpty() && warning != null -> Invalid(warning)
        else -> Value(exporters, warning)
    }
}
