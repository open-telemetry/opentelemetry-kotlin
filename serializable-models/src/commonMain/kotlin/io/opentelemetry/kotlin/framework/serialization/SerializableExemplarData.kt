package io.opentelemetry.kotlin.framework.serialization

import kotlinx.serialization.Serializable

@Serializable
data class SerializableExemplarData(
    val filteredAttributes: Map<String, String>,
    val epochNanos: Long,
    val spanContext: SerializableSpanContext,
    val longValue: Long? = null,
    val doubleValue: Double? = null,
)
