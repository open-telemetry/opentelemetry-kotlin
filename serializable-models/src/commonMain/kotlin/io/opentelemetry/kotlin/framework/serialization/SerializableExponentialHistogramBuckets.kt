package io.opentelemetry.kotlin.framework.serialization

import kotlinx.serialization.Serializable

@Serializable
data class SerializableExponentialHistogramBuckets(
    val offset: Int,
    val bucketCounts: List<Long>,
)
