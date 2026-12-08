package io.opentelemetry.kotlin.config.yaml

import io.opentelemetry.kotlin.ExperimentalApi
import io.opentelemetry.kotlin.behavior.OpenTelemetryBehavior
import io.opentelemetry.kotlin.behavior.SeverityLevel
import io.opentelemetry.kotlin.config.schema.model.OpenTelemetryConfiguration
import io.opentelemetry.kotlin.config.schema.model.Propagator
import io.opentelemetry.kotlin.config.schema.model.SeverityNumber
import io.opentelemetry.kotlin.config.yaml.logging.toBehavior
import io.opentelemetry.kotlin.config.yaml.tracing.toBehavior
import io.opentelemetry.kotlin.error.NoopSdkErrorHandler
import io.opentelemetry.kotlin.error.SdkError
import io.opentelemetry.kotlin.error.SdkErrorHandler
import io.opentelemetry.kotlin.error.SdkErrorSeverity

/**
 * Maps a declarative config file onto the behavior it supplies, as one layer. A file of a newer minor
 * `file_format` than the SDK supports is used, with a warning to [sdkErrorHandler]. Components the SDK cannot
 * build from a config file, such as propagators, are dropped and reported to [sdkErrorHandler].
 */
@OptIn(ExperimentalApi::class)
fun OpenTelemetryConfiguration.toBehavior(
    sdkErrorHandler: SdkErrorHandler = NoopSdkErrorHandler,
): OpenTelemetryBehavior = OpenTelemetryBehavior(
    fileFormat = fileFormat,
    disabled = disabled,
    logLevel = logLevel?.toSeverityLevel(),
    distribution = distribution,
    attributeLimits = attributeLimits?.toBehavior(sdkErrorHandler),
    resource = resource?.toBehavior(sdkErrorHandler),
    loggerProvider = loggerProvider?.toBehavior(sdkErrorHandler),
    tracerProvider = tracerProvider?.toBehavior(sdkErrorHandler),
).also { behavior ->
    OpenTelemetryBehavior.newerFileFormatWarning(behavior.fileFormat)?.let { message ->
        sdkErrorHandler.onError(
            SdkError.ApiMisuse(
                api = "file_format",
                message = message,
                severity = SdkErrorSeverity.WARNING,
            )
        )
    }
    propagator?.let { reportUnsupportedPropagators(it, sdkErrorHandler) }
}

@OptIn(ExperimentalApi::class)
internal fun SeverityNumber.toSeverityLevel(): SeverityLevel? = when (this) {
    SeverityNumber.TRACE -> SeverityLevel.TRACE
    SeverityNumber.TRACE2 -> SeverityLevel.TRACE2
    SeverityNumber.TRACE3 -> SeverityLevel.TRACE3
    SeverityNumber.TRACE4 -> SeverityLevel.TRACE4
    SeverityNumber.DEBUG -> SeverityLevel.DEBUG
    SeverityNumber.DEBUG2 -> SeverityLevel.DEBUG2
    SeverityNumber.DEBUG3 -> SeverityLevel.DEBUG3
    SeverityNumber.DEBUG4 -> SeverityLevel.DEBUG4
    SeverityNumber.INFO -> SeverityLevel.INFO
    SeverityNumber.INFO2 -> SeverityLevel.INFO2
    SeverityNumber.INFO3 -> SeverityLevel.INFO3
    SeverityNumber.INFO4 -> SeverityLevel.INFO4
    SeverityNumber.WARN -> SeverityLevel.WARN
    SeverityNumber.WARN2 -> SeverityLevel.WARN2
    SeverityNumber.WARN3 -> SeverityLevel.WARN3
    SeverityNumber.WARN4 -> SeverityLevel.WARN4
    SeverityNumber.ERROR -> SeverityLevel.ERROR
    SeverityNumber.ERROR2 -> SeverityLevel.ERROR2
    SeverityNumber.ERROR3 -> SeverityLevel.ERROR3
    SeverityNumber.ERROR4 -> SeverityLevel.ERROR4
    SeverityNumber.FATAL -> SeverityLevel.FATAL
    SeverityNumber.FATAL2 -> SeverityLevel.FATAL2
    SeverityNumber.FATAL3 -> SeverityLevel.FATAL3
    SeverityNumber.FATAL4 -> SeverityLevel.FATAL4
}

@OptIn(ExperimentalApi::class)
private fun reportUnsupportedPropagators(propagator: Propagator, sdkErrorHandler: SdkErrorHandler) {
    val names = propagator.composite.orEmpty().flatMap { entry ->
        listOfNotNull(
            entry.tracecontext?.let { "tracecontext" },
            entry.baggage?.let { "baggage" },
            entry.b3?.let { "b3" },
            entry.b3multi?.let { "b3multi" },
        )
    } + propagator.compositeList.orEmpty().split(',').map(String::trim).filter(String::isNotEmpty)
    names.distinct().forEach { name ->
        sdkErrorHandler.reportUnsupported("propagator", "Propagator '$name'")
    }
}
