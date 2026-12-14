package io.opentelemetry.kotlin.attributes

import io.opentelemetry.kotlin.ReportOnce
import io.opentelemetry.kotlin.error.SdkError
import io.opentelemetry.kotlin.error.SdkErrorHandler
import io.opentelemetry.kotlin.error.SdkErrorSeverity
import io.opentelemetry.kotlin.error.reportError

/**
 * Reports that [api] dropped something because a configured limit was reached. The spec requires
 * this message at most once per span or log record, so [reported] must be owned by that span or
 * log record and later drops are not reported.
 */
internal fun SdkErrorHandler.reportLimitDrop(
    reported: ReportOnce,
    api: String,
    owner: String,
    dropped: String,
) {
    if (reported.tryAcquire()) {
        reportError(
            SdkError.ApiMisuse(
                api = api,
                message = "$dropped dropped because a $owner limit was reached. " +
                    "Later drops on this $owner are not reported.",
                severity = SdkErrorSeverity.WARNING,
            )
        )
    }
}
