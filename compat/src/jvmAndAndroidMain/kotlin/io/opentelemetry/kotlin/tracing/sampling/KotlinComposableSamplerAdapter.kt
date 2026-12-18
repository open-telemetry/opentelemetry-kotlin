package io.opentelemetry.kotlin.tracing.sampling

import io.opentelemetry.kotlin.aliases.OtelJavaAttributes
import io.opentelemetry.kotlin.aliases.OtelJavaComposableSampler
import io.opentelemetry.kotlin.aliases.OtelJavaContext
import io.opentelemetry.kotlin.aliases.OtelJavaLinkData
import io.opentelemetry.kotlin.aliases.OtelJavaSamplingDecision
import io.opentelemetry.kotlin.aliases.OtelJavaSamplingIntent
import io.opentelemetry.kotlin.aliases.OtelJavaSpanKind
import io.opentelemetry.kotlin.aliases.OtelJavaTraceState
import io.opentelemetry.kotlin.attributes.CompatAttributesModel
import io.opentelemetry.kotlin.attributes.toOtelJavaAttributes
import io.opentelemetry.kotlin.context.toOtelKotlinContext
import io.opentelemetry.kotlin.error.SdkErrorHandler
import io.opentelemetry.kotlin.error.guardOrDefault
import io.opentelemetry.kotlin.tracing.ext.toOtelJavaTraceState
import io.opentelemetry.kotlin.tracing.ext.toOtelKotlinSpanKind
import io.opentelemetry.kotlin.tracing.ext.toOtelKotlinSpanLink
import io.opentelemetry.kotlin.tracing.ext.toOtelKotlinTraceState
import java.util.function.BiFunction

/** Sentinel used when the delegate's intent is `null` (never sample); `R` is always < 2^56. */
private const val NEVER_SAMPLE_THRESHOLD: Long = 1L shl 56

private val NEVER_SAMPLE_INTENT = OtelJavaSamplingIntent.create(
    NEVER_SAMPLE_THRESHOLD,
    false,
    OtelJavaAttributes.empty(),
    BiFunction { state, _ -> state },
)

internal class KotlinComposableSamplerAdapter(
    private val delegate: ComposableSampler,
    private val sdkErrorHandler: SdkErrorHandler,
) : OtelJavaComposableSampler {

    override fun getSamplingIntent(
        context: OtelJavaContext,
        name: String,
        spanKind: OtelJavaSpanKind,
        attributes: OtelJavaAttributes,
        links: List<OtelJavaLinkData>,
    ): OtelJavaSamplingIntent = sdkErrorHandler.guardOrDefault(
        NEVER_SAMPLE_INTENT,
        "ComposableSampler.getSamplingIntent failed",
    ) {
        val intent = delegate.getSamplingIntent(
            context.toOtelKotlinContext(),
            name,
            spanKind.toOtelKotlinSpanKind(),
            CompatAttributesModel(attributes.toBuilder()),
            links.map { it.toOtelKotlinSpanLink() },
        )

        val threshold = intent.threshold ?: NEVER_SAMPLE_THRESHOLD
        val javaAttributes = intent.attributesProvider?.invoke()?.toOtelJavaAttributes()
            ?: OtelJavaAttributes.empty()
        val traceStateProvider = intent.traceStateProvider
        val traceStateUpdater: BiFunction<OtelJavaTraceState, OtelJavaSamplingDecision, OtelJavaTraceState> =
            if (traceStateProvider == null) {
                BiFunction { state, _ -> state }
            } else {
                BiFunction { javaTraceState, decision ->
                    sdkErrorHandler.guardOrDefault(javaTraceState, "SamplingIntent.traceStateProvider failed") {
                        val kotlinDecision = SamplingResult.Decision.valueOf(decision.name)
                        traceStateProvider(javaTraceState.toOtelKotlinTraceState(), kotlinDecision)
                            .toOtelJavaTraceState()
                    }
                }
            }

        OtelJavaSamplingIntent.create(threshold, intent.adjustedCountReliable, javaAttributes, traceStateUpdater)
    }

    override fun getDescription(): String =
        sdkErrorHandler.guardOrDefault("ComposableSampler", "ComposableSampler.description failed") { delegate.description }
}
