package io.opentelemetry.kotlin.metrics

import io.opentelemetry.kotlin.ExperimentalApi
import io.opentelemetry.kotlin.aliases.OtelJavaAttributes
import io.opentelemetry.kotlin.aliases.OtelJavaLongGauge
import io.opentelemetry.kotlin.attributes.AttributesMutator
import io.opentelemetry.kotlin.attributes.compatAttributes
import io.opentelemetry.kotlin.context.Context
import io.opentelemetry.kotlin.context.toOtelJavaContext
import io.opentelemetry.kotlin.error.SdkErrorHandler
import io.opentelemetry.kotlin.error.sdkGuard
import io.opentelemetry.kotlin.error.sdkGuardOrDefault

@OptIn(ExperimentalApi::class)
internal class LongGaugeAdapter(
    private val impl: OtelJavaLongGauge,
    override val name: String,
    override val unit: String?,
    override val description: String?,
    private val sdkErrorHandler: SdkErrorHandler,
) : LongGauge {
    override fun enabled(): Boolean =
        sdkErrorHandler.sdkGuardOrDefault(false, "LongGauge.enabled failed") { impl.isEnabled() }

    override fun record(value: Long, context: Context?, attributes: (AttributesMutator.() -> Unit)?) {
        sdkErrorHandler.sdkGuard("LongGauge.record failed") {
            val otelJavaContext = context?.toOtelJavaContext()
            val otelJavaAttributes = attributes?.let { compatAttributes(it).otelJavaAttributes() }
            when {
                otelJavaContext != null ->
                    impl.set(value, otelJavaAttributes ?: OtelJavaAttributes.empty(), otelJavaContext)
                otelJavaAttributes != null -> impl.set(value, otelJavaAttributes)
                else -> impl.set(value)
            }
        }
    }
}
