package io.opentelemetry.kotlin.metrics

import io.opentelemetry.kotlin.config.validateOrUseDefault
import io.opentelemetry.kotlin.error.NoopSdkErrorHandler
import io.opentelemetry.kotlin.error.SdkErrorHandler
import io.opentelemetry.kotlin.error.guardOrDefault
import io.opentelemetry.kotlin.metrics.export.MetricReader
import io.opentelemetry.kotlin.metrics.instrument.InstrumentDescriptor
import io.opentelemetry.kotlin.metrics.view.AttributesProcessor
import io.opentelemetry.kotlin.metrics.view.View

/**
 * Resolved SDK configuration for a metric stream after applying an instrument-matching View.
 *
 * One instrument may produce multiple independently configured streams when multiple Views match.
 *
 * This is a plain class rather than a data class because equality represents the resolved stream
 * configuration rather than the complete [View]. Names are compared case-insensitively to preserve
 * instrument identity, as specified by the specification:
 *
 * https://opentelemetry.io/docs/specs/semconv/general/naming
 *
 * https://opentelemetry.io/docs/specs/otel/metrics/sdk/#measurement-processing
 */
internal class MetricDescriptor private constructor(
    val name: String,
    val description: String?,
    val sourceInstrument: InstrumentDescriptor,
    val view: View?,
    val attributesProcessor: AttributesProcessor,
    val cardinalityLimit: Int,
) {
    val unit: String? = sourceInstrument.unit

    /** Uses case-insensitive version of [name]. */
    override fun equals(other: Any?): Boolean =
        this === other ||
            other is MetricDescriptor &&
            name.equals(other.name, ignoreCase = true) &&
            description.orEmpty() == other.description.orEmpty() &&
            sourceInstrument == other.sourceInstrument &&
            view?.aggregation == other.view?.aggregation &&
            attributesProcessor == other.attributesProcessor &&
            cardinalityLimit == other.cardinalityLimit

    /** Uses case-insensitive version of [name]. */
    override fun hashCode(): Int {
        var result = name.lowercase().hashCode()
        result = 31 * result + description.orEmpty().hashCode()
        result = 31 * result + sourceInstrument.hashCode()
        result = 31 * result + view?.aggregation.hashCode()
        result = 31 * result + attributesProcessor.hashCode()
        result = 31 * result + cardinalityLimit
        return result
    }

    override fun toString(): String =
        "MetricDescriptor(name=$name, description=$description, sourceInstrument=$sourceInstrument, " +
            "view=$view, cardinalityLimit=$cardinalityLimit)"

    companion object {
        /**
         * Creates the descriptor of the stream that [view] produces for [sourceInstrument]. A `null`
         * [view] represents the default stream of an instrument that matched no View. The optional
         * [reader] supplies the default cardinality limit when the View omits a valid limit.
         */
        fun create(
            sourceInstrument: InstrumentDescriptor,
            view: View?,
            attributesProcessor: AttributesProcessor? = view?.attributesProcessor,
            reader: MetricReader? = null,
            sdkErrorHandler: SdkErrorHandler = NoopSdkErrorHandler,
        ): MetricDescriptor = MetricDescriptor(
            name = view?.name ?: sourceInstrument.name,
            description = view?.description ?: sourceInstrument.description,
            sourceInstrument = sourceInstrument,
            view = view,
            attributesProcessor = attributesProcessor ?: AttributesProcessor.Noop,
            cardinalityLimit = view?.cardinalityLimit?.takeIf { it > 0 }
                ?: resolveReaderCardinalityLimit(sourceInstrument, reader, sdkErrorHandler),
        )

        private fun resolveReaderCardinalityLimit(
            instrument: InstrumentDescriptor,
            reader: MetricReader?,
            sdkErrorHandler: SdkErrorHandler,
        ): Int {
            val default = MetricStorage.DEFAULT_MAX_CARDINALITY
            if (reader == null) {
                return default
            }
            val limit = sdkErrorHandler.guardOrDefault(default, "MetricReader.defaultCardinalityLimit failed") {
                reader.defaultCardinalityLimit(instrument.kind)
            }
            return validateOrUseDefault(
                sdkErrorHandler = sdkErrorHandler,
                api = "MetricReader.defaultCardinalityLimit",
                configParameterName = "cardinalityLimit",
                value = limit,
                default = default,
            ) { it > 0 }
        }
    }
}
