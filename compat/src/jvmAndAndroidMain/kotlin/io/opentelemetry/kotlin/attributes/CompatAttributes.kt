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
 * Builds [OtelJavaAttributes] from the user-supplied [block], returning the shared empty instance
 * without allocating a container when [block] is null.
 */
internal fun compatOtelJavaAttributes(block: (AttributesMutator.() -> Unit)?): OtelJavaAttributes = when (block) {
    null -> OtelJavaAttributes.empty()
    else -> compatAttributes(block).otelJavaAttributes()
}

/**
 * Creates a [CompatAttributesModel] populated by the user-supplied [block] for an item that is kept
 * even if [block] throws, such as a log record, span event or span link. A failure is reported to
 * [sdkErrorHandler] as a user code error with [details], and the attributes set before it are kept.
 */
internal fun compatAttributes(
    sdkErrorHandler: SdkErrorHandler,
    details: String,
    block: (AttributesMutator.() -> Unit)?,
): CompatAttributesModel {
    val container = CompatAttributesModel()
    if (block != null) {
        sdkErrorHandler.guard(details) { block(container) }
    }
    return container
}

/**
 * As [compatAttributes] with an [SdkErrorHandler], returning [OtelJavaAttributes] and the shared
 * empty instance when [block] is null.
 */
internal fun compatOtelJavaAttributes(
    sdkErrorHandler: SdkErrorHandler,
    details: String,
    block: (AttributesMutator.() -> Unit)?,
): OtelJavaAttributes = when (block) {
    null -> OtelJavaAttributes.empty()
    else -> compatAttributes(sdkErrorHandler, details, block).otelJavaAttributes()
}
