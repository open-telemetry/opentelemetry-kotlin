package io.opentelemetry.kotlin.tracing

import io.opentelemetry.kotlin.ExperimentalApi
import io.opentelemetry.kotlin.context.Context
import io.opentelemetry.kotlin.error.SdkErrorHandler
import io.opentelemetry.kotlin.error.sdkGuardOrDefault

@OptIn(ExperimentalApi::class)
internal class PropagatingNoopTracer(
    private val sdkErrorHandler: SdkErrorHandler,
) : Tracer {

    private val root = Context.root()
    private val invalidSpanContext = SpanContext.invalid
    private val invalidSpan = Span.nonRecording(invalidSpanContext)

    override fun enabled(): Boolean = false

    override fun startSpan(
        name: String,
        parentContext: Context?,
        spanKind: SpanKind,
        startTimestamp: Long,
        spanType: String?,
        action: (SpanCreationAction.() -> Unit)?
    ): Span =
        sdkErrorHandler.sdkGuardOrDefault(invalidSpan, "Tracer.startSpan failed") {
            val ctx = parentContext ?: Context.current()
            if (ctx == root) {
                return@sdkGuardOrDefault invalidSpan
            }
            val parentSpan = Span.fromContext(ctx)
            val parentSpanContext = parentSpan.spanContext
            when {
                !parentSpanContext.isValid -> invalidSpan
                !parentSpan.isRecording() -> parentSpan
                else -> Span.nonRecording(parentSpanContext)
            }
        }
}
