package io.opentelemetry.kotlin.config.dsl

import io.opentelemetry.kotlin.Clock
import io.opentelemetry.kotlin.ExperimentalApi
import io.opentelemetry.kotlin.error.SdkErrorHandler
import io.opentelemetry.kotlin.init.ExportConfigDsl

/**
 * Supplies the clock and error handler to processors, metric readers and exporters built via the DSL.
 */
@OptIn(ExperimentalApi::class)
class ExportConfigDslImpl(
    override val clock: Clock,
    override val sdkErrorHandler: SdkErrorHandler,
) : ExportConfigDsl
