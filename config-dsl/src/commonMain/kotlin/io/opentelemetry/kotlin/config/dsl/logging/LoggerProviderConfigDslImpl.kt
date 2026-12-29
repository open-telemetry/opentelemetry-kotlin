package io.opentelemetry.kotlin.config.dsl.logging

import io.opentelemetry.kotlin.ExperimentalApi
import io.opentelemetry.kotlin.behavior.BehaviorSupplier
import io.opentelemetry.kotlin.behavior.logging.LogRecordLimitsBehavior
import io.opentelemetry.kotlin.behavior.logging.LogRecordProcessorBehavior
import io.opentelemetry.kotlin.behavior.logging.LoggerProviderBehavior

/**
 * Captures logger provider configuration and maps it onto a behavior.
 */
@OptIn(ExperimentalApi::class)
class LoggerProviderConfigDslImpl : BehaviorSupplier<LoggerProviderBehavior> {

    private var processors: MutableList<LogRecordProcessorBehavior> = mutableListOf()

    private var limits: LogRecordLimitsBehavior? = null

    fun processor(action: LogRecordProcessorConfigDslImpl.() -> Unit) {
        val impl = LogRecordProcessorConfigDslImpl()
        impl.action()
        impl.toBehavior()?.let(processors::add)
    }

    fun limits(action: LogRecordLimitsConfigDslImpl.() -> Unit) {
        val impl = LogRecordLimitsConfigDslImpl()
        impl.action()
        limits = impl.toBehavior()
    }

    override fun toBehavior(): LoggerProviderBehavior =
        LoggerProviderBehavior(processors = processors.toList(), logRecordLimits = limits)
}
