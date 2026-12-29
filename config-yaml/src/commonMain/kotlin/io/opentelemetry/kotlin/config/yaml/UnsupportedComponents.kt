package io.opentelemetry.kotlin.config.yaml

import io.opentelemetry.kotlin.ExperimentalApi
import io.opentelemetry.kotlin.error.GuardedSdkErrorHandler
import io.opentelemetry.kotlin.error.SdkError
import io.opentelemetry.kotlin.error.SdkErrorHandler
import io.opentelemetry.kotlin.error.SdkErrorSeverity

/**
 * Reports a component that the config file schema defines but this SDK cannot build, so it is dropped.
 * The report is guarded, so a throwing handler cannot stop the rest of the file from being mapped.
 *
 * https://opentelemetry.io/docs/specs/otel/configuration/sdk/#create
 */
@OptIn(ExperimentalApi::class)
internal fun SdkErrorHandler.reportUnsupported(section: String, component: String) {
    GuardedSdkErrorHandler(this).onError(
        SdkError.ApiMisuse(
            api = section,
            message = "$component is not supported in configuration files; ignoring",
            severity = SdkErrorSeverity.WARNING,
        )
    )
}
