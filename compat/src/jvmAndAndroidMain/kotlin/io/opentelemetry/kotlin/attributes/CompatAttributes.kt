package io.opentelemetry.kotlin.attributes

import io.opentelemetry.kotlin.aliases.OtelJavaAttributes
import io.opentelemetry.kotlin.error.SdkErrorHandler
import io.opentelemetry.kotlin.error.guard
import io.opentelemetry.kotlin.error.userCode

/**
 * Creates a [CompatAttributesModel] populated by the user-supplied [block], which runs inside
 * [userCode] so that its failures are reported as user code errors.
 */
internal fun compatAttributes(block: (AttributesMutator.() -> Unit)?): CompatAttributesModel {
    val container = CompatAttributesModel()
    if (block != null) {
        userCode { block(container) }
    }
    return container
}

/**
 * Creates a [CompatAttributesModel] populated by the user-supplied [block]. If [block] throws, the
 * failure is reported to this handler with [details] and the attributes set before the throw are
 * kept, so the caller can still record the item they belong to.
 */
internal fun SdkErrorHandler.guardedCompatAttributes(
    details: String,
    block: (AttributesMutator.() -> Unit)?,
): CompatAttributesModel {
    val container = CompatAttributesModel()
    if (block != null) {
        guard(details) { block(container) }
    }
    return container
}

/**
 * As [guardedCompatAttributes], but builds [OtelJavaAttributes] and returns the shared empty
 * instance without allocating a container when [block] is null.
 */
internal fun SdkErrorHandler.guardedOtelJavaAttributes(
    details: String,
    block: (AttributesMutator.() -> Unit)?,
): OtelJavaAttributes = when (block) {
    null -> OtelJavaAttributes.empty()
    else -> guardedCompatAttributes(details, block).otelJavaAttributes()
}
