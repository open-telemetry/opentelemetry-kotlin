package io.opentelemetry.kotlin.tracing.sampling

import io.opentelemetry.kotlin.attributes.AttributeContainer
import io.opentelemetry.kotlin.context.Context
import io.opentelemetry.kotlin.export.OperationResultCode
import io.opentelemetry.kotlin.tracing.SpanContext
import io.opentelemetry.kotlin.tracing.SpanKind
import io.opentelemetry.kotlin.tracing.model.SpanLink

internal class ParentBasedSampler(
    internal val root: Sampler,
    internal val remoteParentSampled: Sampler,
    internal val remoteParentNotSampled: Sampler,
    internal val localParentSampled: Sampler,
    internal val localParentNotSampled: Sampler,
) : Sampler {

    override val description: String
        get() =
            "ParentBased{" +
                "root:${root.description}," +
                "remoteParentSampled:${remoteParentSampled.description}," +
                "remoteParentNotSampled:${remoteParentNotSampled.description}," +
                "localParentSampled:${localParentSampled.description}," +
                "localParentNotSampled:${localParentNotSampled.description}" +
                "}"

    override fun shouldSample(
        context: Context,
        traceIdBytes: ByteArray,
        name: String,
        spanKind: SpanKind,
        attributes: AttributeContainer,
        links: List<SpanLink>,
    ): SamplingResult {
        val parent = SpanContext.fromContext(context)
        val delegate = when {
            !parent.isValid -> root
            parent.isRemote && parent.traceFlags.isSampled -> remoteParentSampled
            parent.isRemote && !parent.traceFlags.isSampled -> remoteParentNotSampled
            parent.traceFlags.isSampled -> localParentSampled
            else -> localParentNotSampled
        }
        return delegate.shouldSample(context, traceIdBytes, name, spanKind, attributes, links)
    }

    override suspend fun shutdown(): OperationResultCode = shutdownSamplers(
        listOf(root, remoteParentSampled, remoteParentNotSampled, localParentSampled, localParentNotSampled)
    )
}
