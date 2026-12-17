package io.opentelemetry.kotlin.init

import io.opentelemetry.kotlin.Clock
import io.opentelemetry.kotlin.ExperimentalApi
import io.opentelemetry.kotlin.ImplementationRestricted
import io.opentelemetry.kotlin.error.SdkErrorHandler

/**
 * Supplies the SDK dependencies needed to construct processors, metric readers and exporters.
 */
@SubclassOptInRequired(ImplementationRestricted::class)
@ExperimentalApi
@ConfigDsl
public interface ExportConfigDsl {

    /**
     * The [Clock] implementation that will be used by the OpenTelemetry implementation.
     */
    public val clock: Clock

    /**
     * The [SdkErrorHandler] used to report errors and misuse of the SDK.
     */
    public val sdkErrorHandler: SdkErrorHandler
}
