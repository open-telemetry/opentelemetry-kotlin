package io.opentelemetry.kotlin.tracing.model

import io.opentelemetry.kotlin.ExperimentalApi
import io.opentelemetry.kotlin.ImplementationRestricted
import io.opentelemetry.kotlin.ThreadSafe
import io.opentelemetry.kotlin.attributes.AttributesMutator
import io.opentelemetry.kotlin.tracing.data.SpanEventData

/**
 * Represents an event that happened on a span
 *
 * https://opentelemetry.io/docs/specs/otel/trace/api/#add-events
 */
@SubclassOptInRequired(ImplementationRestricted::class)
@ExperimentalApi
@ThreadSafe
public interface SpanEvent : SpanEventData, AttributesMutator
