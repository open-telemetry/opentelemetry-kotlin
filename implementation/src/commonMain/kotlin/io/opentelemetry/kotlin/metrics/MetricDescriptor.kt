package io.opentelemetry.kotlin.metrics

import io.opentelemetry.kotlin.metrics.aggregation.Aggregation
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
    val aggregation: Aggregation?,
) {
    val unit: String? = sourceInstrument.unit

    /** Uses case-insensitive version of [name]. */
    override fun equals(other: Any?): Boolean =
        this === other ||
            other is MetricDescriptor &&
            name.equals(other.name, ignoreCase = true) &&
            description.orEmpty() == other.description.orEmpty() &&
            sourceInstrument == other.sourceInstrument &&
            attributesProcessor == other.attributesProcessor &&
            cardinalityLimit == other.cardinalityLimit &&
            aggregation == other.aggregation

    /** Uses case-insensitive version of [name]. */
    override fun hashCode(): Int {
        var result = name.lowercase().hashCode()
        result = 31 * result + description.orEmpty().hashCode()
        result = 31 * result + sourceInstrument.hashCode()
        result = 31 * result + attributesProcessor.hashCode()
        result = 31 * result + cardinalityLimit
        result = 31 * result + aggregation.hashCode()
        return result
    }

    override fun toString(): String =
        "MetricDescriptor(name=$name, description=$description, sourceInstrument=$sourceInstrument, " +
            "view=$view, cardinalityLimit=$cardinalityLimit)"

    companion object {
        /**
         * Creates the descriptor of the stream that [view] produces for [sourceInstrument]. A `null`
         * [view] represents the default stream of an instrument that matched no View. The optional
         * parameters override the View's settings, for example with MetricReader defaults.
         */
        fun create(
            sourceInstrument: InstrumentDescriptor,
            view: View?,
            attributesProcessor: AttributesProcessor? = view?.attributesProcessor
                ?: sourceInstrument.advice.attributeKeys?.let(AttributesProcessor::AllowList),
            cardinalityLimit: Int? = view?.cardinalityLimit,
            aggregation: Aggregation? = view?.aggregation,
        ): MetricDescriptor = MetricDescriptor(
            name = view?.name ?: sourceInstrument.name,
            description = view?.description ?: sourceInstrument.description,
            sourceInstrument = sourceInstrument,
            view = view,
            attributesProcessor = attributesProcessor ?: AttributesProcessor.Noop,
            cardinalityLimit = cardinalityLimit?.takeIf { it > 0 }
                ?: MetricStorage.DEFAULT_MAX_CARDINALITY,
            aggregation = aggregation,
        )
    }
}
