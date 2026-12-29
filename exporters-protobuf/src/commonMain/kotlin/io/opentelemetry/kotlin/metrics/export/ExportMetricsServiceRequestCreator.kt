package io.opentelemetry.kotlin.metrics.export

import io.opentelemetry.kotlin.export.conversion.toProtobuf
import io.opentelemetry.kotlin.metrics.data.MetricData
import io.opentelemetry.kotlin.proto.collector.metrics.v1.ExportMetricsServiceRequest
import io.opentelemetry.kotlin.proto.metrics.v1.ResourceMetrics
import io.opentelemetry.kotlin.proto.metrics.v1.ScopeMetrics

fun List<MetricData>.toProtobufByteArray(): ByteArray =
    ExportMetricsServiceRequest.ADAPTER.encode(toExportMetricsServiceRequest())

internal fun List<MetricData>.toExportMetricsServiceRequest(): ExportMetricsServiceRequest =
    ExportMetricsServiceRequest(
        resource_metrics = toResourceMetrics()
    )

private fun List<MetricData>.toResourceMetrics(): List<ResourceMetrics> =
    groupBy { it.resource }.map { (resource, metricsForResource) ->
        ResourceMetrics(
            resource = resource.toProtobuf(),
            scope_metrics = metricsForResource.groupBy { it.instrumentationScopeInfo }.map { (scope, metrics) ->
                ScopeMetrics(
                    metrics = metrics.map { it.toProtobuf() },
                    scope = scope.toProtobuf(),
                    schema_url = scope.schemaUrl ?: "",
                )
            },
            schema_url = resource.schemaUrl ?: "",
        )
    }
