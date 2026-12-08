package io.opentelemetry.kotlin.tracing.sampling

import io.opentelemetry.kotlin.attributes.AttributeContainer
import io.opentelemetry.kotlin.attributes.EmptyAttributeContainer
import io.opentelemetry.kotlin.context.Context
import io.opentelemetry.kotlin.error.SdkErrorHandler
import io.opentelemetry.kotlin.error.guardOrDefault
import io.opentelemetry.kotlin.tracing.SpanContext
import io.opentelemetry.kotlin.tracing.SpanKind
import io.opentelemetry.kotlin.tracing.model.SpanLink
import kotlin.random.Random

/**
 * A [Sampler] that delegates its sampling preference to a [ComposableSampler], then applies the
 * consistent probability sampling (R >= T) algorithm to reach a final [SamplingResult].
 *
 * https://opentelemetry.io/docs/specs/otel/trace/sdk/#compositesampler
 */
internal class CompositeSampler(
    private val delegate: ComposableSampler,
    private val sdkErrorHandler: SdkErrorHandler,
    private val random: Random = Random.Default,
) : Sampler {

    override fun shouldSample(
        context: Context,
        traceIdBytes: ByteArray,
        name: String,
        spanKind: SpanKind,
        attributes: AttributeContainer,
        links: List<SpanLink>
    ): SamplingResult {
        val traceState = SpanContext.fromContext(context).traceState
        val otelTraceState = OtelTraceState.parse(traceState.get(KnownTraceState.OT))

        val intent = delegate.getSamplingIntent(context, name, spanKind, attributes, links)
        // this unlocks smart-cast
        val intentThreshold = intent.threshold

        val adjustableThreshold = intentThreshold != null && intent.adjustedCountReliable
        val sampled = intentThreshold?.let {
            val randomVal = if (adjustableThreshold) {
                otelTraceState.rv ?: randomnessFromTraceIdBytes(traceIdBytes)
            } else {
                // Use last 56 bits of random number
                random.nextLong() and 0x00FFFFFFFFFFFFFFL
            }
            intentThreshold <= randomVal
        } ?: false

        val decision = if (sampled) {
            SamplingResult.Decision.RECORD_AND_SAMPLE
        } else {
            SamplingResult.Decision.DROP
        }

        // Start from the TraceState the provider returns. ComposableSamplers must not modify `ot`,
        // so `ot` is always derived from the incoming value and written on top.
        val providedTraceState = intent.traceStateProvider?.let { provider ->
            sdkErrorHandler.guardOrDefault(traceState, "Sampling intent traceStateProvider failed") {
                provider(traceState, decision)
            }
        } ?: traceState
        if (sampled && adjustableThreshold) {
            intentThreshold?.let(otelTraceState::setThreshold)
        } else {
            otelTraceState.eraseThreshold()
        }

        val encodedOt = otelTraceState.encode()
        val derivedTraceState = if (encodedOt.isEmpty()) {
            providedTraceState.remove(KnownTraceState.OT)
        } else {
            providedTraceState.put(KnownTraceState.OT, encodedOt)
        }
        val attr = if (sampled) {
            intent.attributesProvider?.let { provider ->
                sdkErrorHandler.guardOrDefault(EmptyAttributeContainer, "Sampling intent attributesProvider failed") {
                    provider()
                }
            } ?: EmptyAttributeContainer
        } else {
            EmptyAttributeContainer
        }

        return SamplingResultImpl(decision, attr, derivedTraceState)
    }

    override val description: String
        get() = "CompositeSampler{${delegate.description}}"
}
