package io.opentelemetry.kotlin.tracing.export

import io.opentelemetry.kotlin.COMPAT_DEFAULT_TIMEOUT_MS
import io.opentelemetry.kotlin.aliases.OtelJavaCompletableResultCode
import io.opentelemetry.kotlin.aliases.OtelJavaContext
import io.opentelemetry.kotlin.aliases.OtelJavaExtendedSpanProcessor
import io.opentelemetry.kotlin.aliases.OtelJavaReadWriteSpan
import io.opentelemetry.kotlin.aliases.OtelJavaReadableSpan
import io.opentelemetry.kotlin.aliases.OtelJavaSpanProcessor
import io.opentelemetry.kotlin.attributes.DEFAULT_ATTRIBUTE_VALUE_DEPTH_LIMIT
import io.opentelemetry.kotlin.context.toOtelKotlinContext
import io.opentelemetry.kotlin.error.SdkErrorHandler
import io.opentelemetry.kotlin.error.guard
import io.opentelemetry.kotlin.error.guardOrDefault
import io.opentelemetry.kotlin.export.telemetryExceptionHandler
import io.opentelemetry.kotlin.launchAsCompletableResultCode
import io.opentelemetry.kotlin.tracing.model.ReadWriteSpanAdapter
import io.opentelemetry.kotlin.tracing.model.ReadableSpanAdapter
import io.opentelemetry.sdk.trace.ReadWriteSpan
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel

internal class OtelJavaSpanProcessorAdapter(
    private val impl: SpanProcessor,
    private val sdkErrorHandler: SdkErrorHandler,
    private val timeoutMs: Long = COMPAT_DEFAULT_TIMEOUT_MS,
    private val attributeValueDepthLimit: Int = DEFAULT_ATTRIBUTE_VALUE_DEPTH_LIMIT,
) : OtelJavaSpanProcessor, OtelJavaExtendedSpanProcessor {

    private val scope by lazy {
        CoroutineScope(SupervisorJob() + Dispatchers.Default + telemetryExceptionHandler("SpanProcessor", sdkErrorHandler))
    }

    override fun onStart(parentContext: OtelJavaContext, span: OtelJavaReadWriteSpan) {
        sdkErrorHandler.guard("SpanProcessor.onStart failed") {
            impl.onStart(
                ReadWriteSpanAdapter(span, sdkErrorHandler, attributeValueDepthLimit = attributeValueDepthLimit),
                parentContext.toOtelKotlinContext(),
            )
        }
    }

    override fun onEnd(span: OtelJavaReadableSpan) {
        sdkErrorHandler.guard("SpanProcessor.onEnd failed") {
            impl.onEnd(ReadableSpanAdapter(span))
        }
    }

    override fun onEnding(span: ReadWriteSpan) {
        sdkErrorHandler.guard("SpanProcessor.onEnding failed") {
            impl.onEnding(
                ReadWriteSpanAdapter(span, sdkErrorHandler, attributeValueDepthLimit = attributeValueDepthLimit)
            )
        }
    }

    override fun isStartRequired(): Boolean =
        sdkErrorHandler.guardOrDefault(true, "SpanProcessor.isStartRequired failed") { impl.isStartRequired() }

    override fun isEndRequired(): Boolean =
        sdkErrorHandler.guardOrDefault(true, "SpanProcessor.isEndRequired failed") { impl.isEndRequired() }

    override fun isOnEndingRequired(): Boolean =
        sdkErrorHandler.guardOrDefault(true, "SpanProcessor.isOnEndingRequired failed") { impl.isOnEndingRequired() }

    override fun forceFlush(): OtelJavaCompletableResultCode =
        scope.launchAsCompletableResultCode(sdkErrorHandler, "SpanProcessor.forceFlush", timeoutMs) {
            impl.forceFlush()
        }

    override fun shutdown(): OtelJavaCompletableResultCode =
        scope.launchAsCompletableResultCode(sdkErrorHandler, "SpanProcessor.shutdown", timeoutMs) {
            impl.shutdown()
        }.whenComplete { scope.cancel() }
}
