package io.opentelemetry.kotlin.tracing.sampling

import io.opentelemetry.kotlin.aliases.OtelJavaAttributes
import io.opentelemetry.kotlin.aliases.OtelJavaContext
import io.opentelemetry.kotlin.aliases.OtelJavaLinkData
import io.opentelemetry.kotlin.aliases.OtelJavaSampler
import io.opentelemetry.kotlin.aliases.OtelJavaSamplingDecision
import io.opentelemetry.kotlin.aliases.OtelJavaSamplingResult
import io.opentelemetry.kotlin.aliases.OtelJavaSpanKind
import io.opentelemetry.kotlin.aliases.OtelJavaTraceState
import io.opentelemetry.kotlin.attributes.attrsFromMap
import io.opentelemetry.kotlin.attributes.convertToMap

/**
 * Enforces the resolved attribute value depth limit on sampling-result attributes. opentelemetry-java
 * copies sampling-result attributes onto the span without any depth handling, so both Kotlin samplers
 * adapted by [OtelJavaSamplerAdapter] and wrapped Java samplers are post-processed here.
 */
internal class DepthLimitedSampler(
    private val delegate: OtelJavaSampler,
    private val depthLimit: Int,
) : OtelJavaSampler {

    override fun shouldSample(
        parentContext: OtelJavaContext,
        traceId: String,
        name: String,
        spanKind: OtelJavaSpanKind,
        attributes: OtelJavaAttributes,
        parentLinks: List<OtelJavaLinkData>,
    ): OtelJavaSamplingResult {
        val result = delegate.shouldSample(parentContext, traceId, name, spanKind, attributes, parentLinks)
        if (depthLimit < 0 || result.attributes.isEmpty) {
            return result
        }
        val javaAttributes = attrsFromMap(result.attributes.convertToMap(), depthLimit)
        return object : OtelJavaSamplingResult {
            override fun getDecision(): OtelJavaSamplingDecision = result.decision
            override fun getAttributes(): OtelJavaAttributes = javaAttributes
            override fun getUpdatedTraceState(parentTraceState: OtelJavaTraceState): OtelJavaTraceState =
                result.getUpdatedTraceState(parentTraceState)
        }
    }

    override fun getDescription(): String = delegate.description
}
