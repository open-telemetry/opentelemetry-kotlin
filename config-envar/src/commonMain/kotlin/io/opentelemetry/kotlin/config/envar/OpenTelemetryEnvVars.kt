package io.opentelemetry.kotlin.config.envar

import io.opentelemetry.kotlin.ExperimentalApi
import io.opentelemetry.kotlin.behavior.BehaviorSupplier
import io.opentelemetry.kotlin.behavior.OpenTelemetryBehavior
import io.opentelemetry.kotlin.behavior.logging.LoggerProviderBehavior
import io.opentelemetry.kotlin.behavior.toSeverityLevel
import io.opentelemetry.kotlin.behavior.tracing.TracerProviderBehavior
import io.opentelemetry.kotlin.config.envar.logging.LogRecordLimitsEnvVars
import io.opentelemetry.kotlin.config.envar.logging.LogRecordProcessorEnvVars
import io.opentelemetry.kotlin.config.envar.metrics.MeterProviderEnvVars
import io.opentelemetry.kotlin.config.envar.reader.EnvVarReadResult.Invalid
import io.opentelemetry.kotlin.config.envar.reader.EnvVarReadResult.Value
import io.opentelemetry.kotlin.config.envar.reader.EnvVarReadWarning
import io.opentelemetry.kotlin.config.envar.reader.ReportingEnvVarReader
import io.opentelemetry.kotlin.config.envar.tracing.SamplerEnvVars
import io.opentelemetry.kotlin.config.envar.tracing.SpanLimitsEnvVars
import io.opentelemetry.kotlin.config.envar.tracing.SpanProcessorEnvVars

/**
 * Maps every environment variable this SDK understands onto [OpenTelemetryBehavior].
 *
 * https://opentelemetry.io/docs/specs/otel/configuration/sdk-environment-variables/
 */
@OptIn(ExperimentalApi::class)
class OpenTelemetryEnvVars(
    private val reader: ReportingEnvVarReader,
) : BehaviorSupplier<OpenTelemetryBehavior> {
    /**
     * No Environment variables for [OpenTelemetryBehavior.distribution].
     * See https://opentelemetry.io/docs/specs/otel/configuration/sdk-environment-variables/#general-sdk-configuration.
     */
    override fun toBehavior(): OpenTelemetryBehavior = OpenTelemetryBehavior(
        disabled = reader.readBoolean(SDK_DISABLED),
        logLevel = reader.readStringAndTransform(LOG_LEVEL) { value ->
            value.toSeverityLevel()?.let { Value(it) }
                ?: Invalid(EnvVarReadWarning(LOG_LEVEL, "Unknown value '$value'; ignoring"))
        },
        entities = null, // TODO: Add support for entities. Blocked by !1251.
        resource = ResourceEnvVars(reader).toBehavior(),
        attributeLimits = AttributeLimitsEnvVars(reader).toBehavior(),
        propagator = PropagatorEnvVars(reader).toBehavior(),
        tracerProvider = TracerProviderBehavior(
            spanLimits = SpanLimitsEnvVars(reader).toBehavior(),
            sampler = SamplerEnvVars(reader).toBehavior(),
            processors = listOf(SpanProcessorEnvVars(reader).toBehavior()),
        ),
        loggerProvider = LoggerProviderBehavior(
            logRecordLimits = LogRecordLimitsEnvVars(reader).toBehavior(),
            processors = listOf(LogRecordProcessorEnvVars(reader).toBehavior()),
        ),
        meterProvider = MeterProviderEnvVars(reader).toBehavior(),
    )

    internal companion object {
        const val OTLP_ENDPOINT = "OTEL_EXPORTER_OTLP_ENDPOINT"
        const val OTLP_TIMEOUT = "OTEL_EXPORTER_OTLP_TIMEOUT"
        const val OTLP_HEADERS = "OTEL_EXPORTER_OTLP_HEADERS"

        const val SDK_DISABLED = "OTEL_SDK_DISABLED"
        const val LOG_LEVEL = "OTEL_LOG_LEVEL"
    }
}
