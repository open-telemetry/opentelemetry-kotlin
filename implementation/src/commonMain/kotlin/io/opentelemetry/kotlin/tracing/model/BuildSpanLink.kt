package io.opentelemetry.kotlin.tracing.model

import io.opentelemetry.kotlin.attributes.AttributesMutator
import io.opentelemetry.kotlin.error.SdkErrorHandler
import io.opentelemetry.kotlin.error.guard
import io.opentelemetry.kotlin.init.config.SpanLimitConfig
import io.opentelemetry.kotlin.tracing.SpanContext
import io.opentelemetry.kotlin.tracing.SpanLinkImpl

/**
 * Builds a single [SpanLink] with per-link attribute limits applied.
 *
 * Returns null if the link has an invalid [SpanContext] and both its
 * attributes and trace state are empty, as per: https://opentelemetry.io/docs/specs/otel/trace/api/#link
 *
 * Extracted as a shared helper so that [SpanModel] and [SpanCreationCollector]
 * apply the same limits without duplicating the logic.
 */
internal fun buildSpanLink(
    spanContext: SpanContext,
    attributes: (AttributesMutator.() -> Unit)?,
    spanLimitConfig: SpanLimitConfig,
    sdkErrorHandler: SdkErrorHandler,
): SpanLink? {
    val link = SpanLinkImpl(
        spanContext = spanContext,
        attributeLimit = spanLimitConfig.attributeCountPerLinkLimit,
        attributeValueLengthLimit = spanLimitConfig.attributeValueLengthLimit,
        attributeValueDepthLimit = spanLimitConfig.attributeValueDepthLimit,
    )
    if (attributes != null) {
        sdkErrorHandler.guard("Span link attributes failed") { attributes(link) }
    }
    if (!spanContext.isValid && link.attributes.isEmpty() && spanContext.traceState.asMap().isEmpty()) {
        return null
    }
    return link
}
