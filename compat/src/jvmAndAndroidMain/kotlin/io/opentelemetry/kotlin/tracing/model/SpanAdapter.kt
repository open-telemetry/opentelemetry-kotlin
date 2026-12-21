package io.opentelemetry.kotlin.tracing.model

import io.opentelemetry.kotlin.aliases.OtelJavaContext
import io.opentelemetry.kotlin.aliases.OtelJavaImplicitContextKeyed
import io.opentelemetry.kotlin.aliases.OtelJavaReadableSpan
import io.opentelemetry.kotlin.aliases.OtelJavaScope
import io.opentelemetry.kotlin.aliases.OtelJavaSpan
import io.opentelemetry.kotlin.attributes.AttributeContainer
import io.opentelemetry.kotlin.attributes.AttributesMutator
import io.opentelemetry.kotlin.attributes.OtelJavaAttributesMutator
import io.opentelemetry.kotlin.attributes.attributeSink
import io.opentelemetry.kotlin.attributes.compatOtelJavaAttributes
import io.opentelemetry.kotlin.attributes.convertToMap
import io.opentelemetry.kotlin.error.SdkError
import io.opentelemetry.kotlin.error.SdkErrorHandler
import io.opentelemetry.kotlin.error.SdkErrorSeverity
import io.opentelemetry.kotlin.error.reportError
import io.opentelemetry.kotlin.error.sdkGuard
import io.opentelemetry.kotlin.error.sdkGuardOrDefault
import io.opentelemetry.kotlin.tracing.Span
import io.opentelemetry.kotlin.tracing.SpanContext
import io.opentelemetry.kotlin.tracing.SpanCreationAction
import io.opentelemetry.kotlin.tracing.SpanKind
import io.opentelemetry.kotlin.tracing.StatusData
import io.opentelemetry.kotlin.tracing.ext.toOtelJavaStatusData
import io.opentelemetry.kotlin.tracing.toOtelJavaSpanContext
import io.opentelemetry.kotlin.tracing.toOtelKotlinSpanContext
import java.util.concurrent.TimeUnit

/**
 * Reports a blank span name as API misuse, matching the `implementation` module.
 * Returns true when [name] is blank and the caller should not use it.
 */
internal fun SdkErrorHandler.reportBlankSpanName(name: String, api: String): Boolean {
    if (name.isNotBlank()) {
        return false
    }
    reportError(
        SdkError.ApiMisuse(
            api = api,
            message = "Span name must be non-empty",
            severity = SdkErrorSeverity.WARNING,
        )
    )
    return true
}

internal class SpanAdapter(
    val impl: OtelJavaSpan,
    override val parent: SpanContext,
    val spanKind: SpanKind,
    private val sdkErrorHandler: SdkErrorHandler,
) : Span,
    AttributeContainer,
    SpanCreationAction,
    OtelJavaImplicitContextKeyed,
    AttributesMutator by OtelJavaAttributesMutator(impl.attributeSink(), sdkErrorHandler, "Span") {

    override val spanContext: SpanContext = impl.spanContext.toOtelKotlinSpanContext()

    override val attributes: Map<String, Any>
        get() = sdkErrorHandler.sdkGuardOrDefault(emptyMap(), "Span.attributes failed") {
            (impl as? OtelJavaReadableSpan)?.attributes?.convertToMap().orEmpty()
        }

    override fun setName(name: String) {
        if (sdkErrorHandler.reportBlankSpanName(name, "Span.setName")) {
            return
        }
        sdkErrorHandler.sdkGuard("Span.setName failed") {
            impl.updateName(name)
        }
    }

    override fun setStatus(status: StatusData) {
        sdkErrorHandler.sdkGuard("Span.setStatus failed") {
            status.toOtelJavaStatusData().let {
                impl.setStatus(it.statusCode, it.description)
            }
        }
    }

    override fun end() {
        sdkErrorHandler.sdkGuard("Span.end failed") {
            impl.end()
        }
    }

    override fun end(timestamp: Long) {
        sdkErrorHandler.sdkGuard("Span.end failed") {
            if (timestamp > 0) {
                impl.end(timestamp, TimeUnit.NANOSECONDS)
            } else {
                impl.end()
            }
        }
    }

    override fun isRecording(): Boolean = impl.isRecording

    override fun addLink(
        spanContext: SpanContext,
        attributes: (AttributesMutator.() -> Unit)?
    ) = sdkErrorHandler.sdkGuard("Span.addLink failed") {
        impl.addLink(spanContext.toOtelJavaSpanContext(), compatOtelJavaAttributes(attributes))
    }

    override fun addEvent(
        name: String,
        timestamp: Long,
        attributes: (AttributesMutator.() -> Unit)?
    ) = sdkErrorHandler.sdkGuard("Span.addEvent failed") {
        val otelJavaAttributes = compatOtelJavaAttributes(attributes)
        // As with the span start: left unset, the SDK stamps the event with the clock it times the span by.
        if (timestamp > 0) {
            impl.addEvent(name, otelJavaAttributes, timestamp, TimeUnit.NANOSECONDS)
        } else {
            impl.addEvent(name, otelJavaAttributes)
        }
    }

    override fun storeInContext(context: OtelJavaContext): OtelJavaContext? {
        return impl.storeInContext(context)
    }

    override fun makeCurrent(): OtelJavaScope? =
        sdkErrorHandler.sdkGuardOrDefault(OtelJavaScope.noop(), "Span.makeCurrent failed") {
            impl.makeCurrent()
        }

    /**
     * Adapters wrapping the same opentelemetry-java span instance are equal. This makes a processor's
     * [ReadWriteSpan.createdSpan] equal to the adapter the tracer returned, which is only created after
     * opentelemetry-java has called onStart.
     */
    override fun equals(other: Any?): Boolean = other is SpanAdapter && other.impl === impl

    override fun hashCode(): Int = System.identityHashCode(impl)
}
