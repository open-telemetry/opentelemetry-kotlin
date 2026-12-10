package io.opentelemetry.kotlin.export

/**
 * A transport-independent OTLP/HTTP request. Header names in [headers] are unique, ignoring case,
 * and never include Content-Type, which is carried by [contentType].
 *
 * Transports must read at most [maxResponseBodyBytes] + 1 bytes of the response body, so that
 * an oversized body can be detected without buffering it all.
 */
internal class OtlpHttpRequest(
    val url: String,
    val contentType: String,
    val headers: Map<String, String>,
    val body: ByteArray,
    val maxResponseBodyBytes: Long,
)

/**
 * Sends OTLP/HTTP requests, isolating [OtlpClient] and [OtlpResponseProcessor] from the HTTP
 * library.
 *
 * Implementations normalize the response into an [OtlpHttpResponse] and may throw on network
 * failure. Compression and timeouts are configured on the underlying HTTP client.
 */
internal interface OtlpHttpTransport {

    suspend fun send(request: OtlpHttpRequest): OtlpHttpResponse

    /** Releases any resources the transport owns. Must be idempotent. */
    fun release()
}
