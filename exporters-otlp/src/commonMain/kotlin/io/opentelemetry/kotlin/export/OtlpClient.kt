package io.opentelemetry.kotlin.export

import io.opentelemetry.kotlin.error.SdkErrorHandler
import io.opentelemetry.kotlin.error.guardOrDefaultSuspend
import io.opentelemetry.kotlin.error.reportUserCodeError
import io.opentelemetry.kotlin.error.sdkGuard
import io.opentelemetry.kotlin.error.sdkGuardOrDefault
import io.opentelemetry.kotlin.export.OtlpResponse.EncodingFailed
import io.opentelemetry.kotlin.export.OtlpResponse.Unknown
import io.opentelemetry.kotlin.logging.data.LogRecordData
import io.opentelemetry.kotlin.logging.export.deserializeLogRecordPartialSuccess
import io.opentelemetry.kotlin.logging.export.toProtobufByteArray
import io.opentelemetry.kotlin.metrics.data.MetricData
import io.opentelemetry.kotlin.metrics.export.deserializeMetricPartialSuccess
import io.opentelemetry.kotlin.metrics.export.toProtobufByteArray
import io.opentelemetry.kotlin.tracing.data.SpanData
import io.opentelemetry.kotlin.tracing.export.deserializeTraceRecordPartialSuccess
import io.opentelemetry.kotlin.tracing.export.toProtobufByteArray
import kotlinx.coroutines.withTimeoutOrNull

internal class OtlpClient(
    val baseUrl: String,
    private val transport: OtlpHttpTransport,
    private val sdkErrorHandler: SdkErrorHandler,
    internal val signalEndpoint: String? = null,
    private val headers: suspend () -> Map<String, String> = { emptyMap() },
    private val headersTimeoutMs: Long = EXPORT_REQUEST_TIMEOUT_MS,
    private val maxRequestBodyBytes: Int = DEFAULT_MAX_REQUEST_BODY_BYTES,
) {

    /** Releases resources owned by the transport, such as an SDK-owned HTTP client. */
    internal fun release() {
        sdkErrorHandler.sdkGuard("Failed to release OTLP HTTP client") {
            transport.release()
        }
    }

    private val userAgent = "OTel-OTLP-Exporter-Kotlin/${BuildKonfig.VERSION}"
    private val responseProcessor = OtlpResponseProcessor(sdkErrorHandler)

    suspend fun exportLogs(telemetry: List<LogRecordData>): OtlpResponse = exportTelemetry(
        OtlpEndpoint.Logs,
        telemetry::toProtobufByteArray,
        ByteArray::deserializeLogRecordPartialSuccess
    )

    suspend fun exportMetrics(telemetry: List<MetricData>): OtlpResponse = exportTelemetry(
        OtlpEndpoint.Metrics,
        telemetry::toProtobufByteArray,
        ByteArray::deserializeMetricPartialSuccess
    )

    suspend fun exportTraces(telemetry: List<SpanData>): OtlpResponse = exportTelemetry(
        OtlpEndpoint.Traces,
        telemetry::toProtobufByteArray,
        ByteArray::deserializeTraceRecordPartialSuccess
    )

    private suspend fun exportTelemetry(
        endpoint: OtlpEndpoint,
        requestSerializer: () -> ByteArray,
        parsePartialSuccess: (body: ByteArray) -> OtlpPartialSuccess?,
    ): OtlpResponse {
        val body = sdkErrorHandler.sdkGuardOrDefault(null, "OTLP request encoding failed") {
            requestSerializer()
        } ?: return EncodingFailed
        if (body.size > maxRequestBodyBytes) {
            sdkErrorHandler.reportUserCodeError(
                IllegalStateException("OTLP request body exceeded $maxRequestBodyBytes bytes (size=${body.size})"),
                "OTLP request discarded",
            )
            return OtlpResponse.RequestTooLarge
        }
        return sendRequest(endpoint, body, parsePartialSuccess)
    }

    private suspend fun sendRequest(
        endpoint: OtlpEndpoint,
        body: ByteArray,
        parsePartialSuccess: (body: ByteArray) -> OtlpPartialSuccess?,
    ): OtlpResponse = sdkErrorHandler.guardOrDefaultSuspend(Unknown, "OTLP export failed") {
        val url = signalEndpoint ?: if (baseUrl.endsWith('/')) {
            "$baseUrl${endpoint.path}"
        } else {
            "$baseUrl/${endpoint.path}"
        }
        // A hung provider would otherwise hold an export worker indefinitely.
        val requestHeaders = if (headersTimeoutMs == 0L) {
            headers()
        } else {
            withTimeoutOrNull(headersTimeoutMs) { headers() } ?: run {
                sdkErrorHandler.reportUserCodeError(
                    IllegalStateException("headers() did not complete within $headersTimeoutMs ms"),
                    "OTLP headers provider timed out",
                )
                emptyMap()
            }
        }
        val mergedHeaders = mergeHeaders(requestHeaders)
        val request = OtlpHttpRequest(
            url = url,
            contentType = mergedHeaders.remove(CONTENT_TYPE_KEY)?.second ?: PROTOBUF_CONTENT_TYPE,
            headers = mergedHeaders.values.toMap(),
            body = body,
            maxResponseBodyBytes = MAX_RESPONSE_BODY_BYTES,
        )
        responseProcessor.classify(transport.send(request), parsePartialSuccess)
    }

    /**
     * Merges the SDK defaults with [userHeaders], keyed by lowercase name because HTTP header names
     * are case-insensitive. A user-supplied header overrides an SDK default or an earlier user header
     * of the same name.
     */
    private fun mergeHeaders(userHeaders: Map<String, String>): MutableMap<String, Pair<String, String>> {
        val merged = linkedMapOf(USER_AGENT_KEY to (USER_AGENT_HEADER to userAgent))
        userHeaders.forEach { (name, value) -> merged[name.lowercase()] = name to value }
        return merged
    }

    private companion object {
        const val PROTOBUF_CONTENT_TYPE = "application/x-protobuf"
        const val USER_AGENT_HEADER = "User-Agent"
        const val USER_AGENT_KEY = "user-agent"
        const val CONTENT_TYPE_KEY = "content-type"
    }
}
