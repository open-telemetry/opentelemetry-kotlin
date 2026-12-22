package io.opentelemetry.kotlin.metrics.encode

import io.opentelemetry.kotlin.encode.OtlpJsonEncoder
import io.opentelemetry.kotlin.framework.serialization.SerializableMetricData
import io.opentelemetry.kotlin.framework.serialization.conversion.toSerializable
import io.opentelemetry.kotlin.metrics.data.MetricData
import kotlinx.serialization.KSerializer

class JsonMetricEncoder : OtlpJsonEncoder<MetricData, SerializableMetricData> {
    override fun getSerializable(value: MetricData): SerializableMetricData =
        value.toSerializable()

    override fun getSerializer(): KSerializer<SerializableMetricData> =
        SerializableMetricData.serializer()
}
