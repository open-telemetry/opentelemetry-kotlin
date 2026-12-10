package io.opentelemetry.kotlin.export

/**
 * A transport-independent view of an OTLP/HTTP response.
 *
 * [retryAfterMs] is the Retry-After delay normalized by the transport, or null when the header is
 * absent or malformed. [OtlpResponseProcessor] only uses it for retryable responses.
 * [body] is capped by the transport at [OtlpHttpRequest.maxResponseBodyBytes] + 1 bytes so that a
 * hostile server cannot exhaust memory; [OtlpResponseProcessor] rejects anything larger.
 */
internal class OtlpHttpResponse(
    val statusCode: Int,
    val retryAfterMs: Long?,
    val body: ByteArray,
)

internal const val MAX_RESPONSE_BODY_BYTES: Long = 4 * 1024 * 1024
