@file:Suppress("DEPRECATION")

package io.opentelemetry.kotlin.tracing

import io.opentelemetry.kotlin.InstrumentationScopeInfo
import io.opentelemetry.kotlin.resource.Resource
import io.opentelemetry.kotlin.tracing.data.SpanData
import io.opentelemetry.kotlin.tracing.data.SpanEventData
import io.opentelemetry.kotlin.tracing.data.SpanLinkData
import io.opentelemetry.kotlin.tracing.model.ReadableSpan

/**
 * An immutable snapshot of a span's state.
 */
class SpanDataImpl(
    override val name: String,
    override val status: StatusData,
    override val parent: SpanContext,
    override val spanContext: SpanContext,
    override val spanKind: SpanKind,
    override val spanType: String?,
    override val startTimestamp: Long,
    override val endTimestamp: Long?,
    override val attributes: Map<String, Any>,
    @Deprecated("Span events are deprecated. Use log records with an event name instead.")
    override val events: List<SpanEventData>,
    @Deprecated("Span events are deprecated. Use log records with an event name instead.")
    override val droppedEventsCount: Int,
    override val links: List<SpanLinkData>,
    override val droppedLinksCount: Int,
    override val resource: Resource,
    override val instrumentationScopeInfo: InstrumentationScopeInfo,
    override val isEnded: Boolean,
    override val droppedAttributesCount: Int = 0,
) : ReadableSpan {
    override fun toSpanData(): SpanData = this
}
