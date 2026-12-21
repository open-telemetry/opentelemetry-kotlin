package io.opentelemetry.kotlin.tracing.data

import io.opentelemetry.kotlin.FakeInstrumentationScopeInfo
import io.opentelemetry.kotlin.InstrumentationScopeInfo
import io.opentelemetry.kotlin.resource.FakeResource
import io.opentelemetry.kotlin.resource.Resource
import io.opentelemetry.kotlin.tracing.FakeSpanContext
import io.opentelemetry.kotlin.tracing.SpanContext
import io.opentelemetry.kotlin.tracing.SpanKind
import io.opentelemetry.kotlin.tracing.StatusData

class FakeSpanData(
    override val name: String = "span",
    override val status: StatusData = StatusData.Ok,
    override val parent: SpanContext = FakeSpanContext.INVALID,
    override val spanContext: SpanContext = FakeSpanContext.INVALID,
    override val spanKind: SpanKind = SpanKind.INTERNAL,
    override val startTimestamp: Long = 1000,
    override val endTimestamp: Long = 2000,
    override val resource: Resource = FakeResource(),
    override val instrumentationScopeInfo: InstrumentationScopeInfo = FakeInstrumentationScopeInfo(),
    override val attributes: Map<String, Any> = mapOf("key" to "value"),
    @Deprecated("Span events are deprecated. Use log records with an event name instead.")
    @Suppress("DEPRECATION")
    override val events: List<SpanEventData> = listOf(FakeSpanEventData()),
    @Deprecated("Span events are deprecated. Use log records with an event name instead.")
    override val droppedEventsCount: Int = 0,
    override val links: List<SpanLinkData> = listOf(FakeSpanLinkData()),
    override val droppedLinksCount: Int = 0,
    override val isEnded: Boolean = true,
    override val droppedAttributesCount: Int = 0,
    override val spanType: String? = null,
) : SpanData
