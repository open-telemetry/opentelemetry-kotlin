package io.opentelemetry.kotlin.init

import io.opentelemetry.kotlin.ExperimentalApi
import io.opentelemetry.kotlin.ImplementationRestricted
import io.opentelemetry.kotlin.metrics.instrument.InstrumentKind

/**
 * Selects instruments and configures the metric stream for each match.
 * Repeated blocks refine the same selector or stream within this View.
 *
 * https://opentelemetry.io/docs/specs/otel/metrics/sdk/#view
 */
@SubclassOptInRequired(ImplementationRestricted::class)
@ExperimentalApi
@ConfigDsl
public interface ViewConfigDsl {
    /** Restricts the instruments matched by this View. By default, all instruments match. */
    public fun selector(action: InstrumentSelectorConfigDsl.() -> Unit)

    /** Overrides stream settings for the selected instruments. */
    public fun stream(action: ViewStreamConfigDsl.() -> Unit)
}

/** All specified criteria must match. A `null` criterion imposes no restriction. */
@SubclassOptInRequired(ImplementationRestricted::class)
@ExperimentalApi
@ConfigDsl
public interface InstrumentSelectorConfigDsl {
    /** Case-insensitive instrument name pattern. `*` matches any sequence and `?` one character. */
    public var name: String?

    /** Instrument type to match. */
    public var kind: InstrumentKind?

    /** Exact instrument unit. An empty string matches instruments without a unit. */
    public var unit: String?

    /** Exact name of the meter that created the instrument. */
    public var meterName: String?

    /** Exact version of the meter. */
    public var meterVersion: String?

    /** Exact schema URL of the meter. */
    public var meterSchemaUrl: String?
}

/** Optional metric stream overrides. `null` values leave the corresponding defaults in effect. */
@SubclassOptInRequired(ImplementationRestricted::class)
@ExperimentalApi
@ConfigDsl
public interface ViewStreamConfigDsl {
    /** Replaces the instrument name. Only set this when the selector matches a single instrument. */
    public var name: String?

    /** Replaces the instrument description. */
    public var description: String?

    /** Keys to retain. An empty set removes all attributes. `null` defers to instrument advice. */
    public var attributeKeys: Set<String>?

    /**
     * Aggregation to use instead of the metric reader's choice. If the aggregation is incompatible
     * with a matching instrument, the SDK warns and ignores this `View` for that instrument.
     */
    public var aggregation: ViewAggregation?

    /** Maximum number of distinct attribute sets. Non-positive values use the reader default. */
    public var cardinalityLimit: Int?
}

/** Aggregation strategies for a metric stream. */
@ExperimentalApi
public enum class ViewAggregation {
    /** Select an aggregation based on the instrument kind and advice. */
    DEFAULT,

    /** Discard measurements. */
    DROP,

    /** Add measurements together. */
    SUM,

    /** Keep the most recent measurement. */
    LAST_VALUE,

    /** Group measurements into buckets with explicit boundaries. */
    EXPLICIT_BUCKET_HISTOGRAM,

    /** Group measurements into base-2 exponential buckets. */
    BASE2_EXPONENTIAL_BUCKET_HISTOGRAM,
}
