package io.opentelemetry.kotlin.metrics

import io.opentelemetry.kotlin.ExperimentalApi
import io.opentelemetry.kotlin.aliases.OtelJavaAttributes
import io.opentelemetry.kotlin.aliases.OtelJavaDoubleUpDownCounter
import io.opentelemetry.kotlin.attributes.AttributesMutator
import io.opentelemetry.kotlin.attributes.compatAttributes
import io.opentelemetry.kotlin.context.Context
import io.opentelemetry.kotlin.context.toOtelJavaContext
import io.opentelemetry.kotlin.error.SdkErrorHandler
import io.opentelemetry.kotlin.error.sdkGuard
import io.opentelemetry.kotlin.error.sdkGuardOrDefault

@OptIn(ExperimentalApi::class)
internal class DoubleUpDownCounterAdapter(
    private val impl: OtelJavaDoubleUpDownCounter,
    override val name: String,
    override val unit: String?,
    override val description: String?,
    private val sdkErrorHandler: SdkErrorHandler,
) : DoubleUpDownCounter {
    override fun enabled(): Boolean =
        sdkErrorHandler.sdkGuardOrDefault(false, "DoubleUpDownCounter.enabled failed") {
            impl.isEnabled()
        }

    override fun add(value: Double, context: Context?, attributes: (AttributesMutator.() -> Unit)?) {
        sdkErrorHandler.sdkGuard("DoubleUpDownCounter.add failed") {
            val otelJavaContext = context?.toOtelJavaContext()
            val otelJavaAttributes = attributes?.let { compatAttributes(it).otelJavaAttributes() }
            when {
                otelJavaContext != null ->
                    impl.add(value, otelJavaAttributes ?: OtelJavaAttributes.empty(), otelJavaContext)
                otelJavaAttributes != null -> impl.add(value, otelJavaAttributes)
                else -> impl.add(value)
            }
        }
    }
}
