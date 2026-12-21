package io.opentelemetry.kotlin.tracing.data

import io.opentelemetry.kotlin.InstrumentationScopeInfo
import io.opentelemetry.kotlin.aliases.OtelJavaSpanData
import io.opentelemetry.kotlin.attributes.convertToMap
import io.opentelemetry.kotlin.droppedCount
import io.opentelemetry.kotlin.resource.Resource
import io.opentelemetry.kotlin.resource.ResourceAdapter
import io.opentelemetry.kotlin.scope.toOtelKotlinInstrumentationScopeInfo
import io.opentelemetry.kotlin.tracing.SpanContext
import io.opentelemetry.kotlin.tracing.SpanKind
import io.opentelemetry.kotlin.tracing.StatusData
import io.opentelemetry.kotlin.tracing.ext.toOtelKotlinSpanKind
import io.opentelemetry.kotlin.tracing.ext.toOtelKotlinStatusData
import io.opentelemetry.kotlin.tracing.toOtelKotlinSpanContext

internal class SpanDataAdapter(
    val impl: OtelJavaSpanData,
) : SpanData {
    override val name: String = impl.name
    override val status: StatusData = impl.status.toOtelKotlinStatusData()
    override val parent: SpanContext = impl.parentSpanContext.toOtelKotlinSpanContext()
    override val spanContext: SpanContext = impl.spanContext.toOtelKotlinSpanContext()
    override val spanKind: SpanKind = impl.kind.toOtelKotlinSpanKind()

    // opentelemetry-java does not support span types
    override val spanType: String? = null
    override val startTimestamp: Long = impl.startEpochNanos
    override val endTimestamp: Long? = impl.endEpochNanos.takeIf { impl.hasEnded() }
    override val attributes: Map<String, Any> = impl.attributes.convertToMap()

    @Deprecated("Span events are deprecated. Use log records with an event name instead.")
    @Suppress("DEPRECATION")
    override val events: List<SpanEventData> = impl.events.map { SpanEventDataAdapter(it) }

    @Deprecated("Span events are deprecated. Use log records with an event name instead.")
    override val droppedEventsCount: Int = droppedCount(impl.totalRecordedEvents, impl.events.size)
    override val links: List<SpanLinkData> = impl.links.map { SpanLinkDataAdapter(it) }
    override val droppedLinksCount: Int = droppedCount(impl.totalRecordedLinks, impl.links.size)
    override val resource: Resource = ResourceAdapter(impl.resource)
    override val instrumentationScopeInfo: InstrumentationScopeInfo = impl.instrumentationScopeInfo.toOtelKotlinInstrumentationScopeInfo()
    override val isEnded: Boolean = impl.hasEnded()
    override val droppedAttributesCount: Int = droppedCount(impl.totalAttributeCount, impl.attributes.size())
}
