package io.opentelemetry.kotlin.metrics.export

import io.opentelemetry.kotlin.ExperimentalApi
import io.opentelemetry.kotlin.error.FakeSdkErrorHandler
import io.opentelemetry.kotlin.error.SdkErrorHandler
import io.opentelemetry.kotlin.export.OtlpHttpExporterConfig
import io.opentelemetry.kotlin.metrics.data.AggregationTemporality
import io.opentelemetry.kotlin.metrics.instrument.InstrumentKind
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalApi::class)
internal class OtlpMetricExporterConfigTest {

    @Test
    fun testDefaults() {
        val errorHandler = FakeSdkErrorHandler()
        val resolved = resolveOtlpMetricConfig(
            sdkErrorHandler = errorHandler,
            baseConfig = OtlpHttpExporterConfig(),
            getEnvVar = { null },
            block = null,
        )
        assertEquals(OtlpMetricTemporalityPreference.CUMULATIVE, resolved.temporalityPreference)
        assertEquals(
            OtlpDefaultHistogramAggregation.EXPLICIT_BUCKET_HISTOGRAM,
            resolved.defaultHistogramAggregation,
        )
        assertTrue(errorHandler.errors.isEmpty())
    }

    @Test
    fun testTemporalityPreferenceEnvVar() {
        val cases = mapOf(
            "cumulative" to OtlpMetricTemporalityPreference.CUMULATIVE,
            "CUMULATIVE" to OtlpMetricTemporalityPreference.CUMULATIVE,
            "delta" to OtlpMetricTemporalityPreference.DELTA,
            "Delta" to OtlpMetricTemporalityPreference.DELTA,
            "lowmemory" to OtlpMetricTemporalityPreference.LOW_MEMORY,
            "LowMemory" to OtlpMetricTemporalityPreference.LOW_MEMORY,
            "   " to OtlpMetricTemporalityPreference.CUMULATIVE,
        )
        for ((envValue, expected) in cases) {
            val errorHandler = FakeSdkErrorHandler()
            val resolved = resolveOtlpMetricConfig(
                sdkErrorHandler = errorHandler,
                baseConfig = OtlpHttpExporterConfig(),
                getEnvVar = { name ->
                    if (name == OTEL_EXPORTER_OTLP_METRICS_TEMPORALITY_PREFERENCE) {
                        envValue
                    } else {
                        null
                    }
                },
                block = null,
            )
            assertEquals(expected, resolved.temporalityPreference)
            assertTrue(errorHandler.errors.isEmpty())
        }
    }

    @Test
    fun testInvalidTemporalityPreferenceEnvVarFallsBackToDefault() {
        val errorHandler = FakeSdkErrorHandler()
        val resolved = resolveOtlpMetricConfig(
            sdkErrorHandler = errorHandler,
            baseConfig = OtlpHttpExporterConfig(),
            getEnvVar = { name ->
                if (name == OTEL_EXPORTER_OTLP_METRICS_TEMPORALITY_PREFERENCE) {
                    "invalid"
                } else {
                    null
                }
            },
            block = null,
        )
        assertEquals(OtlpMetricTemporalityPreference.CUMULATIVE, resolved.temporalityPreference)
        assertEquals(1, errorHandler.errors.size)
    }

    @Test
    fun testDefaultHistogramAggregationEnvVar() {
        val cases = mapOf(
            "explicit_bucket_histogram" to OtlpDefaultHistogramAggregation.EXPLICIT_BUCKET_HISTOGRAM,
            "EXPLICIT_BUCKET_HISTOGRAM" to OtlpDefaultHistogramAggregation.EXPLICIT_BUCKET_HISTOGRAM,
            "base2_exponential_bucket_histogram" to
                OtlpDefaultHistogramAggregation.BASE2_EXPONENTIAL_BUCKET_HISTOGRAM,
            "Base2_Exponential_Bucket_Histogram" to
                OtlpDefaultHistogramAggregation.BASE2_EXPONENTIAL_BUCKET_HISTOGRAM,
            "   " to OtlpDefaultHistogramAggregation.EXPLICIT_BUCKET_HISTOGRAM,
        )
        for ((envValue, expected) in cases) {
            val errorHandler = FakeSdkErrorHandler()
            val resolved = resolveOtlpMetricConfig(
                sdkErrorHandler = errorHandler,
                baseConfig = OtlpHttpExporterConfig(),
                getEnvVar = { name ->
                    if (name == OTEL_EXPORTER_OTLP_METRICS_DEFAULT_HISTOGRAM_AGGREGATION) {
                        envValue
                    } else {
                        null
                    }
                },
                block = null,
            )
            assertEquals(expected, resolved.defaultHistogramAggregation)
            assertTrue(errorHandler.errors.isEmpty())
        }
    }

    @Test
    fun testInvalidDefaultHistogramAggregationEnvVarFallsBackToDefault() {
        val errorHandler = FakeSdkErrorHandler()
        val resolved = resolveOtlpMetricConfig(
            sdkErrorHandler = errorHandler,
            baseConfig = OtlpHttpExporterConfig(),
            getEnvVar = { name ->
                if (name == OTEL_EXPORTER_OTLP_METRICS_DEFAULT_HISTOGRAM_AGGREGATION) {
                    "unknown"
                } else {
                    null
                }
            },
            block = null,
        )
        assertEquals(
            OtlpDefaultHistogramAggregation.EXPLICIT_BUCKET_HISTOGRAM,
            resolved.defaultHistogramAggregation,
        )
        assertEquals(1, errorHandler.errors.size)
    }

    @Test
    fun testDslOverridesEnvVars() {
        val errorHandler = FakeSdkErrorHandler()
        val resolved = resolveOtlpMetricConfig(
            sdkErrorHandler = errorHandler,
            baseConfig = OtlpHttpExporterConfig(),
            getEnvVar = { name ->
                when (name) {
                    OTEL_EXPORTER_OTLP_METRICS_TEMPORALITY_PREFERENCE -> "delta"
                    OTEL_EXPORTER_OTLP_METRICS_DEFAULT_HISTOGRAM_AGGREGATION ->
                        "base2_exponential_bucket_histogram"
                    else -> null
                }
            },
        ) {
            temporalityPreference = OtlpMetricTemporalityPreference.LOW_MEMORY
            defaultHistogramAggregation = OtlpDefaultHistogramAggregation.EXPLICIT_BUCKET_HISTOGRAM
        }
        assertEquals(OtlpMetricTemporalityPreference.LOW_MEMORY, resolved.temporalityPreference)
        assertEquals(
            OtlpDefaultHistogramAggregation.EXPLICIT_BUCKET_HISTOGRAM,
            resolved.defaultHistogramAggregation,
        )
        assertTrue(errorHandler.errors.isEmpty())
    }

    @Test
    fun testAggregationTemporalityForHistogram() {
        assertEquals(
            AggregationTemporality.CUMULATIVE,
            OtlpMetricTemporalityPreference.CUMULATIVE.aggregationTemporality(InstrumentKind.HISTOGRAM),
        )
        assertEquals(
            AggregationTemporality.DELTA,
            OtlpMetricTemporalityPreference.DELTA.aggregationTemporality(InstrumentKind.HISTOGRAM),
        )
        assertEquals(
            AggregationTemporality.DELTA,
            OtlpMetricTemporalityPreference.LOW_MEMORY.aggregationTemporality(InstrumentKind.HISTOGRAM),
        )
    }

    @Test
    fun testThrowingErrorHandlerFallsBackToDefaults() {
        val throwingHandler = SdkErrorHandler { throw IllegalStateException("error handler failed") }
        val resolved = resolveOtlpMetricConfig(
            sdkErrorHandler = throwingHandler,
            baseConfig = OtlpHttpExporterConfig(),
            getEnvVar = { name ->
                when (name) {
                    OTEL_EXPORTER_OTLP_METRICS_TEMPORALITY_PREFERENCE -> "invalid"
                    OTEL_EXPORTER_OTLP_METRICS_DEFAULT_HISTOGRAM_AGGREGATION -> "invalid"
                    else -> null
                }
            },
            block = null,
        )
        assertEquals(OtlpMetricTemporalityPreference.CUMULATIVE, resolved.temporalityPreference)
        assertEquals(
            OtlpDefaultHistogramAggregation.EXPLICIT_BUCKET_HISTOGRAM,
            resolved.defaultHistogramAggregation,
        )
    }
}
