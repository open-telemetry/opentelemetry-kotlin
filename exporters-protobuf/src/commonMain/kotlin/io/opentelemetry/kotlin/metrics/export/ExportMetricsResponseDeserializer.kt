package io.opentelemetry.kotlin.metrics.export

import io.opentelemetry.kotlin.export.OtlpPartialSuccess
import io.opentelemetry.kotlin.proto.collector.metrics.v1.ExportMetricsServiceResponse

/**
 * Parses the `partial_success` field of a metric export response, returning null when it is absent,
 * empty (equivalent to absent per the OTLP spec), or the body cannot be decoded.
 */
fun ByteArray.deserializeMetricPartialSuccess(): OtlpPartialSuccess? =
    runCatching { ExportMetricsServiceResponse.ADAPTER.decode(this).partial_success }
        .getOrNull()
        ?.takeIf { it.rejected_data_points > 0L || it.error_message.isNotEmpty() }
        ?.let { OtlpPartialSuccess(it.rejected_data_points, it.error_message) }

fun ByteArray.deserializeMetricErrorMessage(): String? =
    deserializeMetricPartialSuccess()?.errorMessage
