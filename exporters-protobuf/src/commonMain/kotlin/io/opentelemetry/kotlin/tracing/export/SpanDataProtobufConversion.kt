@file:Suppress("DEPRECATION")

package io.opentelemetry.kotlin.tracing.export

import io.opentelemetry.kotlin.InstrumentationScopeInfo
import io.opentelemetry.kotlin.export.conversion.createKeyValues
import io.opentelemetry.kotlin.export.conversion.deserializedSpanContext
import io.opentelemetry.kotlin.export.conversion.toAttributeMap
import io.opentelemetry.kotlin.export.conversion.toFlagsInt
import io.opentelemetry.kotlin.export.conversion.toW3CString
import io.opentelemetry.kotlin.resource.Resource
import io.opentelemetry.kotlin.tracing.data.SpanEventData
import io.opentelemetry.kotlin.tracing.data.SpanLinkData
import io.opentelemetry.kotlin.tracing.data.SpanData
import io.opentelemetry.kotlin.tracing.StatusCode
import io.opentelemetry.kotlin.tracing.StatusData
import io.opentelemetry.kotlin.tracing.SpanContext
import io.opentelemetry.kotlin.tracing.SpanKind
import io.opentelemetry.kotlin.proto.trace.v1.Span
import io.opentelemetry.kotlin.proto.trace.v1.SpanFlags
import io.opentelemetry.kotlin.proto.trace.v1.Status
import okio.ByteString
import okio.ByteString.Companion.toByteString

fun SpanData.toProtobuf() = Span(
    name = name,
    trace_id = spanContext.traceIdBytes.toByteString(),
    span_id = spanContext.spanIdBytes.toByteString(),
    trace_state = spanContext.traceState.toW3CString(),
    flags = spanContext.toSpanFlagsInt(remoteContext = parent),
    parent_span_id = if (parent.isValid) parent.spanIdBytes.toByteString() else ByteString.EMPTY,
    kind = spanKind.toProtoSpanKind(),
    type = spanType.orEmpty(),
    start_time_unix_nano = startTimestamp,
    end_time_unix_nano = endTimestamp ?: 0,
    attributes = attributes.createKeyValues(),
    status = Status(
        message = status.description ?: "",
        code = status.statusCode.toProtoStatusCode(),
    ),
    events = events.toSpanEvent(),
    dropped_events_count = droppedEventsCount,
    links = links.toSpanLink(),
    dropped_links_count = droppedLinksCount,
    dropped_attributes_count = droppedAttributesCount
)

internal fun Span.toSpanData(
    resource: Resource,
    instrumentationScopeInfo: InstrumentationScopeInfo
): SpanData = DeserializedSpanData(
    name = name,
    status = status?.toStatusData() ?: StatusData.Unset,
    parent = deserializedSpanContext(
        traceIdBytes = trace_id.toByteArray(),
        spanIdBytes = parent_span_id.toByteArray(),
        isRemote = flags.isRemoteContext(),
    ),
    spanContext = deserializedSpanContext(
        traceIdBytes = trace_id.toByteArray(),
        spanIdBytes = span_id.toByteArray(),
        flags = flags,
        traceStateString = trace_state,
    ),
    spanKind = kind.toSpanKind(),
    spanType = type.ifEmpty { null },
    startTimestamp = start_time_unix_nano,
    endTimestamp = end_time_unix_nano,
    resource = resource,
    instrumentationScopeInfo = instrumentationScopeInfo,
    attributes = attributes.toAttributeMap(),
    events = events.map { it.toEventData() },
    droppedEventsCount = dropped_events_count,
    links = links.map { it.toLinkData() },
    droppedLinksCount = dropped_links_count,
    isEnded = true,
    droppedAttributesCount = dropped_attributes_count
)

private fun List<SpanEventData>.toSpanEvent(): List<Span.Event> = map { it.toSpanEvent() }

private fun SpanEventData.toSpanEvent(): Span.Event = Span.Event(
    name = name,
    time_unix_nano = timestamp,
    attributes = attributes.createKeyValues(),
    dropped_attributes_count = droppedAttributesCount
)

private fun List<SpanLinkData>.toSpanLink() = map { it.toLinkData() }

private fun SpanLinkData.toLinkData() = Span.Link(
    trace_id = spanContext.traceIdBytes.toByteString(),
    span_id = spanContext.spanIdBytes.toByteString(),
    trace_state = spanContext.traceState.toW3CString(),
    flags = spanContext.toSpanFlagsInt(remoteContext = spanContext),
    attributes = attributes.createKeyValues(),
    dropped_attributes_count = droppedAttributesCount
)

private fun SpanContext.toSpanFlagsInt(remoteContext: SpanContext): Int {
    var flags = traceFlags.toFlagsInt()
    if (remoteContext.isValid) {
        flags = flags or SpanFlags.SPAN_FLAGS_CONTEXT_HAS_IS_REMOTE_MASK.value
        if (remoteContext.isRemote) {
            flags = flags or SpanFlags.SPAN_FLAGS_CONTEXT_IS_REMOTE_MASK.value
        }
    }
    return flags
}

private fun Int.isRemoteContext(): Boolean =
    (this and SpanFlags.SPAN_FLAGS_CONTEXT_HAS_IS_REMOTE_MASK.value) != 0 &&
        (this and SpanFlags.SPAN_FLAGS_CONTEXT_IS_REMOTE_MASK.value) != 0

private fun StatusCode.toProtoStatusCode(): Status.StatusCode = when (this) {
    StatusCode.UNSET -> Status.StatusCode.STATUS_CODE_UNSET
    StatusCode.OK -> Status.StatusCode.STATUS_CODE_OK
    StatusCode.ERROR -> Status.StatusCode.STATUS_CODE_ERROR
}

private fun SpanKind.toProtoSpanKind(): Span.SpanKind = when (this) {
    SpanKind.SERVER -> Span.SpanKind.SPAN_KIND_SERVER
    SpanKind.CLIENT -> Span.SpanKind.SPAN_KIND_CLIENT
    SpanKind.PRODUCER -> Span.SpanKind.SPAN_KIND_PRODUCER
    SpanKind.CONSUMER -> Span.SpanKind.SPAN_KIND_CONSUMER
    SpanKind.INTERNAL -> Span.SpanKind.SPAN_KIND_INTERNAL
}

private fun Span.SpanKind.toSpanKind(): SpanKind = when (this) {
    Span.SpanKind.SPAN_KIND_SERVER -> SpanKind.SERVER
    Span.SpanKind.SPAN_KIND_CLIENT -> SpanKind.CLIENT
    Span.SpanKind.SPAN_KIND_PRODUCER -> SpanKind.PRODUCER
    Span.SpanKind.SPAN_KIND_CONSUMER -> SpanKind.CONSUMER
    else -> SpanKind.INTERNAL
}

private fun Status.toStatusData(): StatusData = when (code) {
    Status.StatusCode.STATUS_CODE_OK -> StatusData.Ok
    Status.StatusCode.STATUS_CODE_ERROR -> StatusData.Error(message.ifEmpty { null })
    else -> StatusData.Unset
}

private fun Span.Event.toEventData(): SpanEventData = DeserializedSpanEventData(
    name = name,
    timestamp = time_unix_nano,
    attributes = attributes.toAttributeMap(),
    droppedAttributesCount = dropped_attributes_count
)

private fun Span.Link.toLinkData(): SpanLinkData = DeserializedSpanLinkData(
    spanContext = deserializedSpanContext(
        traceIdBytes = trace_id.toByteArray(),
        spanIdBytes = span_id.toByteArray(),
        flags = flags,
        traceStateString = trace_state,
        isRemote = flags.isRemoteContext(),
    ),
    attributes = attributes.toAttributeMap(),
    droppedAttributesCount = dropped_attributes_count
)

private class DeserializedSpanData(
    override val name: String,
    override val status: StatusData,
    override val parent: SpanContext,
    override val spanContext: SpanContext,
    override val spanKind: SpanKind,
    override val spanType: String?,
    override val startTimestamp: Long,
    override val endTimestamp: Long?,
    override val resource: Resource,
    override val instrumentationScopeInfo: InstrumentationScopeInfo,
    override val attributes: Map<String, Any>,
    @Deprecated("Span events are deprecated. Use log records with an event name instead.")
    override val events: List<SpanEventData>,
    @Deprecated("Span events are deprecated. Use log records with an event name instead.")
    override val droppedEventsCount: Int,
    override val links: List<SpanLinkData>,
    override val droppedLinksCount: Int,
    override val isEnded: Boolean,
    override val droppedAttributesCount: Int
) : SpanData

private class DeserializedSpanEventData(
    override val name: String,
    override val timestamp: Long,
    override val attributes: Map<String, Any>,
    override val droppedAttributesCount: Int
) : SpanEventData

private class DeserializedSpanLinkData(
    override val spanContext: SpanContext,
    override val attributes: Map<String, Any>,
    override val droppedAttributesCount: Int
) : SpanLinkData
