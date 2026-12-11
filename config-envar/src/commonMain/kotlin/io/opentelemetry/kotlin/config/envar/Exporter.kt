package io.opentelemetry.kotlin.config.envar

enum class Exporter(val value: String) {
    CONSOLE("console"),
    OTLP("otlp"),
    LOGGING("logging"),
    NONE("none"),
    OTLP_STDOUT("otlp/stdout");

    companion object {
        fun fromValue(value: String): Exporter? = Exporter.entries.find { it.value == value }
    }
}

/**
 * The exporters named in an `OTEL_*_EXPORTER` list. [firstUnknown] is the first name that is not a
 * known exporter, lowercased, or `null` if every name is known.
 */
internal class ExporterSelection(
    val console: Boolean,
    val otlp: Boolean,
    val firstUnknown: String?,
)

/**
 * Selects exporters from [names] in a single pass, so the cost is linear in the number of names.
 */
internal fun selectExporters(names: List<String>): ExporterSelection {
    var console = false
    var otlp = false
    var firstUnknown: String? = null
    for (name in names) {
        val key = name.lowercase()
        when (Exporter.fromValue(key)) {
            Exporter.CONSOLE -> console = true
            Exporter.OTLP -> otlp = true
            null -> firstUnknown = firstUnknown ?: key
            else -> Unit // Known exporters that are not yet supported.
        }
    }
    return ExporterSelection(console = console, otlp = otlp, firstUnknown = firstUnknown)
}
