package io.opentelemetry.kotlin.config.yaml

import io.opentelemetry.kotlin.ExperimentalApi
import io.opentelemetry.kotlin.error.SdkError
import io.opentelemetry.kotlin.error.SdkErrorHandler
import io.opentelemetry.kotlin.error.SdkErrorSeverity

/**
 * Reports a component that the config file schema defines but this SDK cannot build, so it is dropped.
 *
 * https://opentelemetry.io/docs/specs/otel/configuration/sdk/#create
 */
@OptIn(ExperimentalApi::class)
internal fun SdkErrorHandler.reportUnsupported(section: String, component: String) {
    onError(
        SdkError.ApiMisuse(
            api = section,
            message = "$component is not supported in configuration files; ignoring",
            severity = SdkErrorSeverity.WARNING,
        )
    )
}
