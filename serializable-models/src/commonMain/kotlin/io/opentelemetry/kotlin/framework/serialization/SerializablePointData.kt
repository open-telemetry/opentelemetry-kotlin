@file:UseSerializers(OtlpDoubleSerializer::class)

package io.opentelemetry.kotlin.framework.serialization

import kotlinx.serialization.Serializable
import kotlinx.serialization.UseSerializers

/**
 * One point of any metric shape. A long and a double value are kept apart so
 * that a long above 2^53 survives the round trip.
 */
@Serializable
data class SerializablePointData(
    val attributes: Map<String, String>,
    val startEpochNanos: Long,
    val epochNanos: Long,
    val exemplars: List<SerializableExemplarData> = emptyList(),
    val longValue: Long? = null,
    val doubleValue: Double? = null,
    val count: Long? = null,
    val sum: Double? = null,
    val min: Double? = null,
    val max: Double? = null,
    val boundaries: List<Double>? = null,
    val counts: List<Long>? = null,
    val scale: Int? = null,
    val zeroCount: Long? = null,
    val zeroThreshold: Double? = null,
    val positiveBuckets: SerializableExponentialHistogramBuckets? = null,
    val negativeBuckets: SerializableExponentialHistogramBuckets? = null,
)
