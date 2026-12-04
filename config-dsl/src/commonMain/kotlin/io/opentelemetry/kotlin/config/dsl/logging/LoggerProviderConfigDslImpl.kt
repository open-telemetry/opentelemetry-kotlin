package io.opentelemetry.kotlin.config.dsl.logging

import io.opentelemetry.kotlin.ExperimentalApi
import io.opentelemetry.kotlin.behavior.BehaviorSupplier
import io.opentelemetry.kotlin.behavior.logging.LogRecordLimitsBehavior
import io.opentelemetry.kotlin.behavior.logging.LogRecordProcessorBehavior
import io.opentelemetry.kotlin.behavior.logging.LoggerProviderBehavior
import io.opentelemetry.kotlin.init.ExportConfigDsl
import io.opentelemetry.kotlin.logging.export.LogRecordProcessor

/**
 * Captures logger provider configuration and maps it onto a behavior.
 */
@OptIn(ExperimentalApi::class)
class LoggerProviderConfigDslImpl : BehaviorSupplier<LoggerProviderBehavior> {

    private var processor: LogRecordProcessorBehavior? = null

    private var limits: LogRecordLimitsBehavior? = null

    @Suppress("UnusedParameter")
    fun export(action: ExportConfigDsl.() -> LogRecordProcessor) {
        if (processor == null) {
            processor = LogRecordProcessorBehavior()
        }
    }

    fun processor(action: LogRecordProcessorConfigDslImpl.() -> Unit) {
        val impl = LogRecordProcessorConfigDslImpl()
        impl.action()
        processor = impl.toBehavior()
    }

    fun limits(action: LogRecordLimitsConfigDslImpl.() -> Unit) {
        val impl = LogRecordLimitsConfigDslImpl()
        impl.action()
        limits = impl.toBehavior()
    }

    override fun toBehavior(): LoggerProviderBehavior =
        LoggerProviderBehavior(processor = processor, logRecordLimits = limits)
}
