package io.opentelemetry.kotlin.metrics.export

import io.opentelemetry.kotlin.ExperimentalApi
import io.opentelemetry.kotlin.ImplementationRestricted
import io.opentelemetry.kotlin.error.SdkError
import io.opentelemetry.kotlin.error.SdkErrorHandler
import io.opentelemetry.kotlin.error.SdkErrorSeverity
import io.opentelemetry.kotlin.error.guard
import io.opentelemetry.kotlin.error.reportError
import io.opentelemetry.kotlin.export.OtlpHttpExporterConfigDsl
import io.opentelemetry.kotlin.getEnvVarValue
import io.opentelemetry.kotlin.init.ConfigDsl
import io.opentelemetry.kotlin.metrics.data.AggregationTemporality
import io.opentelemetry.kotlin.metrics.instrument.InstrumentKind

internal const val OTEL_EXPORTER_OTLP_METRICS_TEMPORALITY_PREFERENCE =
    "OTEL_EXPORTER_OTLP_METRICS_TEMPORALITY_PREFERENCE"
internal const val OTEL_EXPORTER_OTLP_METRICS_DEFAULT_HISTOGRAM_AGGREGATION =
    "OTEL_EXPORTER_OTLP_METRICS_DEFAULT_HISTOGRAM_AGGREGATION"

/**
 * Preferred aggregation temporality for OTLP metric export.
 *
 * https://opentelemetry.io/docs/specs/otel/metrics/sdk_exporters/otlp/#additional-environment-variable-configuration
 */
@ExperimentalApi
public enum class OtlpMetricTemporalityPreference {
    /** All instruments use cumulative temporality. */
    CUMULATIVE,

    /**
     * Counters, asynchronous counters, and histograms use delta temporality;
     * up-down counters and gauges use cumulative temporality.
     */
    DELTA,

    /**
     * Synchronous counters and histograms use delta temporality;
     * asynchronous counters and up-down counters use cumulative temporality.
     */
    LOW_MEMORY,
    ;

    /**
     * Returns the [AggregationTemporality] for the given [instrumentKind].
     */
    public fun aggregationTemporality(instrumentKind: InstrumentKind): AggregationTemporality =
        when (this) {
            CUMULATIVE -> AggregationTemporality.CUMULATIVE
            DELTA -> when (instrumentKind) {
                InstrumentKind.COUNTER,
                InstrumentKind.OBSERVABLE_COUNTER,
                InstrumentKind.HISTOGRAM,
                -> AggregationTemporality.DELTA

                InstrumentKind.UP_DOWN_COUNTER,
                InstrumentKind.OBSERVABLE_UP_DOWN_COUNTER,
                InstrumentKind.GAUGE,
                InstrumentKind.OBSERVABLE_GAUGE,
                -> AggregationTemporality.CUMULATIVE
            }

            LOW_MEMORY -> when (instrumentKind) {
                InstrumentKind.COUNTER,
                InstrumentKind.HISTOGRAM,
                -> AggregationTemporality.DELTA

                InstrumentKind.OBSERVABLE_COUNTER,
                InstrumentKind.UP_DOWN_COUNTER,
                InstrumentKind.OBSERVABLE_UP_DOWN_COUNTER,
                InstrumentKind.GAUGE,
                InstrumentKind.OBSERVABLE_GAUGE,
                -> AggregationTemporality.CUMULATIVE
            }
        }
}

/**
 * Default aggregation for histogram instruments in OTLP metric export.
 *
 * https://opentelemetry.io/docs/specs/otel/metrics/sdk_exporters/otlp/#additional-environment-variable-configuration
 */
@ExperimentalApi
public enum class OtlpDefaultHistogramAggregation {
    /** Explicit bucket histogram aggregation. */
    EXPLICIT_BUCKET_HISTOGRAM,

    /** Base-2 exponential bucket histogram aggregation. */
    BASE2_EXPONENTIAL_BUCKET_HISTOGRAM,
}

/**
 * Configures an OTLP HTTP metric exporter.
 */
@SubclassOptInRequired(ImplementationRestricted::class)
@ExperimentalApi
@ConfigDsl
public interface OtlpHttpMetricExporterConfigDsl : OtlpHttpExporterConfigDsl {

    /**
     * Preferred aggregation temporality for exported metrics.
     * Defaults to [OtlpMetricTemporalityPreference.CUMULATIVE], or the value of
     * `OTEL_EXPORTER_OTLP_METRICS_TEMPORALITY_PREFERENCE` if set.
     */
    public var temporalityPreference: OtlpMetricTemporalityPreference

    /**
     * Default aggregation for all instrument kinds.
     *
     * When set, this function takes precedence over [defaultHistogramAggregation] and
     * `OTEL_EXPORTER_OTLP_METRICS_DEFAULT_HISTOGRAM_AGGREGATION`. If the function throws,
     * [DefaultAggregation.DEFAULT] is used and the failure is reported.
     */
    public var defaultAggregation: (InstrumentKind) -> DefaultAggregation

    /**
     * Default aggregation for histogram instruments when [defaultAggregation] is not set.
     * Defaults to [OtlpDefaultHistogramAggregation.EXPLICIT_BUCKET_HISTOGRAM], or the value of
     * `OTEL_EXPORTER_OTLP_METRICS_DEFAULT_HISTOGRAM_AGGREGATION` if set. An explicit DSL value
     * takes precedence over the environment variable.
     */
    public var defaultHistogramAggregation: OtlpDefaultHistogramAggregation
}

@OptIn(ExperimentalApi::class)
internal class OtlpHttpMetricExporterConfig(
    internal val base: OtlpHttpExporterConfigDsl,
) : OtlpHttpMetricExporterConfigDsl, OtlpHttpExporterConfigDsl by base {

    override var temporalityPreference: OtlpMetricTemporalityPreference =
        OtlpMetricTemporalityPreference.CUMULATIVE
        set(value) {
            field = value
            temporalityPreferenceConfigured = true
        }
    internal var temporalityPreferenceConfigured: Boolean = false

    override var defaultAggregation: (InstrumentKind) -> DefaultAggregation = {
        DefaultAggregation.DEFAULT
    }
        set(value) {
            field = value
            defaultAggregationConfigured = true
        }
    internal var defaultAggregationConfigured: Boolean = false

    override var defaultHistogramAggregation: OtlpDefaultHistogramAggregation =
        OtlpDefaultHistogramAggregation.EXPLICIT_BUCKET_HISTOGRAM
        set(value) {
            field = value
            defaultHistogramAggregationConfigured = true
        }
    internal var defaultHistogramAggregationConfigured: Boolean = false
}

@OptIn(ExperimentalApi::class)
internal data class ResolvedOtlpMetricConfig(
    val temporalityPreference: OtlpMetricTemporalityPreference,
    val defaultHistogramAggregation: OtlpDefaultHistogramAggregation,
    val defaultAggregation: ((InstrumentKind) -> DefaultAggregation)?,
)

@OptIn(ExperimentalApi::class)
internal fun resolveOtlpMetricConfig(
    sdkErrorHandler: SdkErrorHandler,
    baseConfig: OtlpHttpExporterConfigDsl,
    getEnvVar: (String) -> String? = ::getEnvVarValue,
    block: (OtlpHttpMetricExporterConfigDsl.() -> Unit)?,
): ResolvedOtlpMetricConfig {
    val config = OtlpHttpMetricExporterConfig(baseConfig)
    if (block != null) {
        sdkErrorHandler.guard("Failed to apply OTLP metric exporter config, continuing with partial config") {
            config.block()
        }
    }
    val temporalityPreference = if (config.temporalityPreferenceConfigured) {
        config.temporalityPreference
    } else {
        readTemporalityPreference(sdkErrorHandler, getEnvVar)
    }
    val defaultAggregation = if (config.defaultAggregationConfigured) {
        config.defaultAggregation
    } else {
        null
    }
    val defaultHistogramAggregation = if (config.defaultHistogramAggregationConfigured) {
        config.defaultHistogramAggregation
    } else if (defaultAggregation != null) {
        OtlpDefaultHistogramAggregation.EXPLICIT_BUCKET_HISTOGRAM
    } else {
        readDefaultHistogramAggregation(sdkErrorHandler, getEnvVar)
    }
    return ResolvedOtlpMetricConfig(
        temporalityPreference = temporalityPreference,
        defaultHistogramAggregation = defaultHistogramAggregation,
        defaultAggregation = defaultAggregation,
    )
}

@OptIn(ExperimentalApi::class)
private fun readTemporalityPreference(
    sdkErrorHandler: SdkErrorHandler,
    getEnvVar: (String) -> String?,
): OtlpMetricTemporalityPreference {
    val raw = readEnvVar(OTEL_EXPORTER_OTLP_METRICS_TEMPORALITY_PREFERENCE, getEnvVar)
        ?: return OtlpMetricTemporalityPreference.CUMULATIVE
    return when (raw.lowercase()) {
        "cumulative" -> {
            OtlpMetricTemporalityPreference.CUMULATIVE
        }
        "delta" -> {
            OtlpMetricTemporalityPreference.DELTA
        }
        "lowmemory" -> {
            OtlpMetricTemporalityPreference.LOW_MEMORY
        }
        else -> {
            sdkErrorHandler.reportError(
                SdkError.ApiMisuse(
                    api = "OtlpHttpMetricExporterConfig",
                    message = "Invalid $OTEL_EXPORTER_OTLP_METRICS_TEMPORALITY_PREFERENCE " +
                        "value '$raw', using default CUMULATIVE",
                    severity = SdkErrorSeverity.WARNING,
                )
            )
            OtlpMetricTemporalityPreference.CUMULATIVE
        }
    }
}

@OptIn(ExperimentalApi::class)
private fun readDefaultHistogramAggregation(
    sdkErrorHandler: SdkErrorHandler,
    getEnvVar: (String) -> String?,
): OtlpDefaultHistogramAggregation {
    val raw = readEnvVar(OTEL_EXPORTER_OTLP_METRICS_DEFAULT_HISTOGRAM_AGGREGATION, getEnvVar)
        ?: return OtlpDefaultHistogramAggregation.EXPLICIT_BUCKET_HISTOGRAM
    return when (raw.lowercase()) {
        "explicit_bucket_histogram" -> {
            OtlpDefaultHistogramAggregation.EXPLICIT_BUCKET_HISTOGRAM
        }
        "base2_exponential_bucket_histogram" -> {
            OtlpDefaultHistogramAggregation.BASE2_EXPONENTIAL_BUCKET_HISTOGRAM
        }
        else -> {
            sdkErrorHandler.reportError(
                SdkError.ApiMisuse(
                    api = "OtlpHttpMetricExporterConfig",
                    message = "Invalid $OTEL_EXPORTER_OTLP_METRICS_DEFAULT_HISTOGRAM_AGGREGATION " +
                        "value '$raw', using default EXPLICIT_BUCKET_HISTOGRAM",
                    severity = SdkErrorSeverity.WARNING,
                )
            )
            OtlpDefaultHistogramAggregation.EXPLICIT_BUCKET_HISTOGRAM
        }
    }
}

private fun readEnvVar(name: String, getEnvVar: (String) -> String?): String? = try {
    getEnvVar(name)?.takeUnless { it.isBlank() }
} catch (_: Throwable) {
    null
}
