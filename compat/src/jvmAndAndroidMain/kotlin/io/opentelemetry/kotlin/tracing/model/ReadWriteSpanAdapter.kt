package io.opentelemetry.kotlin.tracing.model

import io.opentelemetry.kotlin.aliases.OtelJavaReadWriteSpan
import io.opentelemetry.kotlin.attributes.AttributesMutator
import io.opentelemetry.kotlin.attributes.OtelJavaAttributesMutator
import io.opentelemetry.kotlin.attributes.attributeSink
import io.opentelemetry.kotlin.attributes.compatOtelJavaAttributes
import io.opentelemetry.kotlin.error.SdkErrorHandler
import io.opentelemetry.kotlin.error.sdkGuard
import io.opentelemetry.kotlin.tracing.Span
import io.opentelemetry.kotlin.tracing.SpanContext
import io.opentelemetry.kotlin.tracing.StatusData
import io.opentelemetry.kotlin.tracing.ext.toOtelJavaStatusData
import io.opentelemetry.kotlin.tracing.toOtelJavaSpanContext
import java.util.concurrent.TimeUnit

internal class ReadWriteSpanAdapter(
    val impl: OtelJavaReadWriteSpan,
    private val sdkErrorHandler: SdkErrorHandler,
    private val readableSpan: ReadableSpanAdapter = ReadableSpanAdapter(impl)
) : ReadWriteSpan,
    ReadableSpan by readableSpan,
    AttributesMutator by OtelJavaAttributesMutator(impl.attributeSink()) {

    override var spanContext: SpanContext = readableSpan.spanContext

    /**
     * opentelemetry-java calls onStart before the tracer wraps the span, so this can't be the
     * instance the caller holds. It returns an equal one instead (see [SpanAdapter.equals]). A
     * [spanContext] override is not reflected, because opentelemetry-java's span context is immutable.
     */
    override val createdSpan: Span
        get() = SpanAdapter(impl, readableSpan.parent, readableSpan.spanKind, sdkErrorHandler)

    override fun setName(name: String) {
        impl.updateName(name)
    }

    override fun setStatus(status: StatusData) {
        val javaStatus = status.toOtelJavaStatusData()
        if (javaStatus.description.isEmpty()) {
            impl.setStatus(javaStatus.statusCode)
        } else {
            impl.setStatus(javaStatus.statusCode, javaStatus.description)
        }
    }

    override fun end() {
        impl.end()
    }

    override fun end(timestamp: Long) {
        if (timestamp > 0) {
            impl.end(timestamp, TimeUnit.NANOSECONDS)
        } else {
            impl.end()
        }
    }

    override fun isRecording(): Boolean = impl.isRecording

    override fun addLink(
        spanContext: SpanContext,
        attributes: (AttributesMutator.() -> Unit)?
    ) = sdkErrorHandler.sdkGuard("Span.addLink failed") {
        impl.addLink(
            spanContext.toOtelJavaSpanContext(),
            compatOtelJavaAttributes(sdkErrorHandler, "Span link attributes failed", attributes),
        )
    }

    override fun addEvent(
        name: String,
        timestamp: Long,
        attributes: (AttributesMutator.() -> Unit)?
    ) = sdkErrorHandler.sdkGuard("Span.addEvent failed") {
        val otelJavaAttributes = compatOtelJavaAttributes(sdkErrorHandler, "Span event attributes failed", attributes)
        if (timestamp > 0) {
            impl.addEvent(name, otelJavaAttributes, timestamp, TimeUnit.NANOSECONDS)
        } else {
            impl.addEvent(name, otelJavaAttributes)
        }
    }
}
