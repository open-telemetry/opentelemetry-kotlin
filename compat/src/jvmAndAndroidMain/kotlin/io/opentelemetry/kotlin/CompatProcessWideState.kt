package io.opentelemetry.kotlin

import io.opentelemetry.kotlin.context.OtelJavaCurrentContextStorage
import io.opentelemetry.kotlin.error.SdkError
import io.opentelemetry.kotlin.error.SdkErrorHandler
import io.opentelemetry.kotlin.error.SdkErrorSeverity

/**
 * Installs the opentelemetry-java bridge as the process-wide context storage, so that Kotlin and
 * Java share one current context, and registers [errorHandler] for API errors.
 *
 * If another storage is already installed it's used instead, and a warning is reported because
 * the Kotlin current context may then not be shared with opentelemetry-java. [api] names the
 * entrypoint in that warning.
 */
@OptIn(ExperimentalApi::class)
internal fun claimCompatProcessWideState(
    api: String,
    errorHandler: SdkErrorHandler,
): ProcessWideSdkRegistry.Registration {
    val registration = ProcessWideSdkRegistry.register(OtelJavaCurrentContextStorage(), errorHandler)
    if (registration.installedStorage == null) {
        errorHandler.onError(
            SdkError.ApiMisuse(
                api = api,
                message = "A CurrentContextStorage is already installed for this process, so it's used instead " +
                    "of opentelemetry-java's ContextStorage. The Kotlin and Java current contexts may not be shared.",
                severity = SdkErrorSeverity.WARNING,
            )
        )
    }
    return registration
}
