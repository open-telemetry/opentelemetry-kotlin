package io.opentelemetry.kotlin.framework.serialization.conversion

import io.opentelemetry.kotlin.framework.serialization.SerializableSpanData
import io.opentelemetry.kotlin.tracing.data.SpanData

@Suppress("DEPRECATION")
fun SpanData.toSerializable() =
    SerializableSpanData(
        name = name,
        kind = spanKind.name,
        statusData = status.toSerializable(),
        spanContext = spanContext.toSerializable(),
        parentSpanContext = parent.toSerializable(),
        startTimestamp = startTimestamp,
        attributes = attributes.toSerializable(),
        events = events.map { it.toSerializable() },
        links = links.map { it.toSerializable() },
        endTimestamp = endTimestamp ?: 0,
        ended = isEnded,
        totalRecordedEvents = events.size,
        totalRecordedLinks = links.size + droppedLinksCount,
        totalAttributeCount = attributes.size,
        resource = resource.toSerializable(),
        instrumentationScopeInfo = instrumentationScopeInfo.toSerializable()
    )
