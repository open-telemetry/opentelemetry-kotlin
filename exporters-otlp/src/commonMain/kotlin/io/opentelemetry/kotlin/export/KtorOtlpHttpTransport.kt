package io.opentelemetry.kotlin.export

import io.ktor.client.HttpClient
import io.ktor.client.plugins.compression.compress
import io.ktor.client.request.header
import io.ktor.client.request.preparePost
import io.ktor.client.request.setBody
import io.ktor.client.request.url
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsChannel
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.contentType
import io.ktor.http.encodedPath
import io.ktor.http.fromHttpToGmtDate
import io.ktor.util.AttributeKey
import io.ktor.utils.io.readRemaining
import kotlinx.coroutines.cancel
import kotlinx.io.readByteArray

/**
 * An [OtlpHttpTransport] backed by a Ktor [HttpClient]. A transport created from an
 * [HttpClientLease] releases the SDK-owned client with it; a caller-supplied client is never closed.
 */
internal class KtorOtlpHttpTransport private constructor(
    private val httpClient: HttpClient,
    private val httpClientLease: HttpClientLease?,
    private val compression: OtlpHttpCompression,
) : OtlpHttpTransport {

    constructor(
        httpClientLease: HttpClientLease,
        compression: OtlpHttpCompression = OtlpHttpCompression.GZIP,
    ) : this(httpClientLease.client, httpClientLease, compression)

    constructor(
        httpClient: HttpClient,
        compression: OtlpHttpCompression = OtlpHttpCompression.GZIP,
    ) : this(httpClient, null, compression)

    override suspend fun send(request: OtlpHttpRequest): OtlpHttpResponse {
        return httpClient.preparePost {
            url(request.url)
            // Some engines send an empty path as-is, which is not a valid request target.
            if (url.encodedPath.isEmpty()) {
                url.encodedPath = "/"
            }
            attributes.put(suppressInstrumentationAttribute, true)
            if (supportsHttpCompression && compression == OtlpHttpCompression.GZIP) {
                compress("gzip")
            }
            contentType(ContentType.parse(request.contentType))
            request.headers.forEach { (name, value) -> header(name, value) }
            setBody(request.body)
        }.execute { response ->
            response.toOtlpHttpResponse()
        }
    }

    override fun release() {
        httpClientLease?.release()
    }

    private suspend fun HttpResponse.toOtlpHttpResponse() = OtlpHttpResponse(
        statusCode = status.value,
        retryAfterMs = parseRetryAfterMs(),
        body = readBoundedBody(),
    )

    /**
     * Reads the response body, capping it at [MAX_RESPONSE_BODY_BYTES] + 1 so that an oversized
     * body can be detected without buffering it all.
     */
    private suspend fun HttpResponse.readBoundedBody(): ByteArray =
        bodyAsChannel().readRemaining(MAX_RESPONSE_BODY_BYTES + 1).use { packet ->
            packet.readByteArray()
        }.also { body ->
            if (body.size > MAX_RESPONSE_BODY_BYTES) {
                // Stop the response producer and gzip decoder together.
                cancel("OTLP response body exceeded $MAX_RESPONSE_BODY_BYTES bytes")
            }
        }

    /**
     * Parses the Retry-After header as milliseconds. The header is either a number of seconds or an
     * HTTP-date relative to when the response was received. Returns null if the header is absent or malformed.
     */
    private fun HttpResponse.parseRetryAfterMs(): Long? {
        val header = headers[HttpHeaders.RetryAfter]?.trim() ?: return null
        if (header.isNotEmpty() && header.all { it in '0'..'9' }) {
            val seconds = header.toLongOrNull() ?: return null
            return seconds.coerceAtMost(Long.MAX_VALUE / 1000L) * 1000L
        }
        val date = runCatching { header.fromHttpToGmtDate() }.getOrNull() ?: return null
        return (date.timestamp - responseTime.timestamp).coerceAtLeast(0)
    }

    private companion object {
        // Keep in sync with OpenTelemetryKtorClientPluginApi.kt
        val suppressInstrumentationAttribute: AttributeKey<Boolean> =
            AttributeKey("opentelemetry-kotlin.suppress-instrumentation")
    }
}
