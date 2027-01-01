package io.opentelemetry.kotlin.framework.serialization

import kotlinx.serialization.Serializable

@Serializable
data class SerializableMetricData(
    val resource: SerializableResource,
    val instrumentationScopeInfo: SerializableInstrumentationScopeInfo,
    val name: String,
    val description: String?,
    val unit: String?,
    val type: String,
    val aggregationTemporality: String? = null,
    val isMonotonic: Boolean? = null,
    val points: List<SerializablePointData>,
)
