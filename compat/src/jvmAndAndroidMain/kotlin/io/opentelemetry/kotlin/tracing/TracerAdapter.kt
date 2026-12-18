package io.opentelemetry.kotlin.tracing

import io.opentelemetry.kotlin.aliases.OtelJavaContext
import io.opentelemetry.kotlin.aliases.OtelJavaSpan
import io.opentelemetry.kotlin.aliases.OtelJavaTracer
import io.opentelemetry.kotlin.context.Context
import io.opentelemetry.kotlin.context.toOtelJavaContext
import io.opentelemetry.kotlin.error.SdkErrorHandler
import io.opentelemetry.kotlin.error.sdkGuardOrDefault
import io.opentelemetry.kotlin.error.userCode
import io.opentelemetry.kotlin.tracing.ext.toOtelJavaSpanKind
import io.opentelemetry.kotlin.tracing.model.CompatSpanCreationState
import io.opentelemetry.kotlin.tracing.model.SpanAdapter
import io.opentelemetry.kotlin.tracing.model.reportBlankSpanName
import java.util.concurrent.TimeUnit

internal class TracerAdapter(
    private val tracer: OtelJavaTracer,
    private val sdkErrorHandler: SdkErrorHandler,
) : Tracer {

    private val invalidSpan: Span by lazy {
        Span.nonRecording(SpanContext.invalid)
    }

    override fun enabled(): Boolean =
        sdkErrorHandler.sdkGuardOrDefault(false, "Tracer.enabled failed") {
            tracer.isEnabled
        }

    override fun startSpan(
        name: String,
        parentContext: Context?,
        spanKind: SpanKind,
        startTimestamp: Long,
        spanType: String?,
        action: (SpanCreationAction.() -> Unit)?
    ): Span {
        val parentCtx = sdkErrorHandler.sdkGuardOrDefault(null, "Tracer.startSpan failed") {
            (parentContext ?: Context.current()).toOtelJavaContext()
        } ?: return invalidSpan

        if (sdkErrorHandler.reportBlankSpanName(name, "Tracer.startSpan")) {
            // the name is required but the parent must not be dropped, so propagate it
            return fallbackSpan(parentCtx)
        }

        return sdkErrorHandler.sdkGuardOrDefault(null, "Tracer.startSpan failed") {
            createSpan(name, parentCtx, spanKind, startTimestamp, action)
        } ?: fallbackSpan(parentCtx)
    }

    private fun createSpan(
        name: String,
        parentCtx: OtelJavaContext,
        spanKind: SpanKind,
        startTimestamp: Long,
        action: (SpanCreationAction.() -> Unit)?
    ): Span {
        val builder = tracer.spanBuilder(name)
            .setSpanKind(spanKind.toOtelJavaSpanKind())
            .setParent(parentCtx)
        // Left unset, the SDK stamps the start with the same clock it uses for end(). Filling it in
        // from [clock] would mix two clocks, skewing durations and ending short spans before they start.
        if (startTimestamp > 0) {
            builder.setStartTimestamp(startTimestamp, TimeUnit.NANOSECONDS)
        }

        val creationState = action?.let { userCode { CompatSpanCreationState().apply(it) } }
        creationState?.applyTo(builder)

        return SpanAdapter(
            impl = builder.startSpan(),
            parent = OtelJavaSpan.fromContext(parentCtx).spanContext.toOtelKotlinSpanContext(),
            spanKind = spanKind,
            sdkErrorHandler = sdkErrorHandler,
        )
    }

    private fun fallbackSpan(parentCtx: OtelJavaContext): Span =
        sdkErrorHandler.sdkGuardOrDefault(invalidSpan) {
            val parent = OtelJavaSpan.fromContext(parentCtx).spanContext.toOtelKotlinSpanContext()
            Span.nonRecording(parent, parent = parent)
        }
}
