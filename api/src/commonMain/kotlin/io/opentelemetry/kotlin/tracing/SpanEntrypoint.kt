package io.opentelemetry.kotlin.tracing

import io.opentelemetry.kotlin.ExperimentalApi
import io.opentelemetry.kotlin.context.Context
import io.opentelemetry.kotlin.context.ContextKey

@OptIn(ExperimentalApi::class)
private val SPAN_KEY: ContextKey<Span> = ContextKey.create("otel-kotlin-span")

@OptIn(ExperimentalApi::class)
private val INVALID_SPAN: Span = Span.nonRecording(SpanContext.invalid)

@OptIn(ExperimentalApi::class)
internal fun spanFromContext(context: Context): Span = context.get(SPAN_KEY) ?: INVALID_SPAN

@OptIn(ExperimentalApi::class)
internal fun storeSpanInContext(context: Context, span: Span): Context = context.set(SPAN_KEY, span)
