package io.opentelemetry.kotlin.export

import io.ktor.client.HttpClient
import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.plugins.HttpTimeoutConfig.Companion.INFINITE_TIMEOUT_MS
import io.opentelemetry.kotlin.ExperimentalApi
import io.opentelemetry.kotlin.ImplementationRestricted
import io.opentelemetry.kotlin.config.validateOrUseDefault
import io.opentelemetry.kotlin.error.SdkErrorHandler
import io.opentelemetry.kotlin.error.guard
import io.opentelemetry.kotlin.error.sdkGuard
import io.opentelemetry.kotlin.getEnvVarValue
import io.opentelemetry.kotlin.init.ConfigDsl

internal const val DEFAULT_OTLP_HTTP_ENDPOINT = "http://localhost:4318"
internal const val DEFAULT_MAX_REQUEST_BODY_BYTES: Int = 64 * 1024 * 1024
internal const val DEFAULT_MAX_RESPONSE_BODY_BYTES: Int = 4 * 1024 * 1024
internal const val DEFAULT_OTLP_HTTP_MAX_CONCURRENT_REQUESTS = 5

internal class OtlpHttpConfig(
    val httpConfig: OtlpHttpClientConfig,
    val exporterSettings: OtlpHttpExporterSettings,
)

internal class OtlpHttpClientConfig(
    val baseUrl: String,
    val signalEndpoint: String?,
    val headers: suspend () -> Map<String, String>,
    val timeoutMs: Long,
    val maxRequestBodyBytes: Int,
    val maxResponseBodyBytes: Int,
    val suppliedClient: HttpClient?,
    val engine: HttpClientEngine?,
    val sdkOwnedEngine: HttpClientEngine?,
    val compression: OtlpHttpCompression = OtlpHttpCompression.GZIP,
)

internal class OtlpHttpExporterSettings(
    val maxConcurrentRequests: Int,
)

/**
 * Configures an OTLP HTTP exporter.
 */
@SubclassOptInRequired(ImplementationRestricted::class)
@ExperimentalApi
@ConfigDsl
public interface OtlpHttpExporterConfigDsl {

    /**
     * Signal-agnostic collector base URL. The signal path is appended automatically.
     * Defaults to `http://localhost:4318`.
     */
    public var endpoint: String

    /**
     * Headers supplied for each export request. The provider may suspend, for example to refresh
     * an authentication token. Defaults to no additional headers.
     *
     * Header names are case-insensitive. A supplied header replaces the SDK's default for the same
     * name, such as User-Agent or Content-Type.
     */
    public var headers: suspend () -> Map<String, String>

    /**
     * HTTP request timeout in milliseconds. Defaults to 10 seconds.
     * Also bounds how long [headers] may take, after which the export is sent without them.
     * The request timeout is ignored when [httpClient] is set.
     */
    public var timeoutMs: Long

    /**
     * Request compression. Defaults to [OtlpHttpCompression.GZIP], or the signal-specific
     * `OTEL_EXPORTER_OTLP_*_COMPRESSION` environment variable, then `OTEL_EXPORTER_OTLP_COMPRESSION`.
     * Explicit configuration takes precedence. Native and JS send uncompressed requests.
     * A supplied [httpClient] must enable request compression in its `ContentEncoding` plugin.
     */
    public var compression: OtlpHttpCompression

    /**
     * Maximum encoded request body size in bytes before compression. Defaults to 64 MiB.
     * Larger requests are discarded without sending or retrying, and reported to [SdkErrorHandler].
     * Must be positive; invalid values are reported and replaced with the default.
     */
    public var maxRequestBodyBytes: Int

    /**
     * Maximum response body size in bytes, counted after decompression. Defaults to 4 MiB.
     * Larger responses are discarded without being parsed or retried, and reported to
     * [SdkErrorHandler]. Must be positive; invalid values are reported and replaced with the default.
     */
    public var maxResponseBodyBytes: Int

    /**
     * Maximum number of telemetry export requests that may be sent concurrently. Defaults to 5.
     * Must be positive and no greater than the exporter's queue capacity; out-of-range values
     * are reported and replaced with the default.
     */
    public var maxConcurrentRequests: Int

    /**
     * Optional Ktor engine. When unset, exporters with the same [timeoutMs] share an SDK-created
     * engine that is closed when the last of them shuts down. An engine you supply is never closed
     * by the SDK; one installed by `configureTls` is SDK-created and closed on shutdown.
     * Ignored when [httpClient] is set.
     */
    public var httpClientEngine: HttpClientEngine?

    /**
     * Optional pre-configured Ktor [HttpClient]. Use this to supply custom authentication,
     * interceptors, or certificates.
     *
     * It's strongly recommended that the supplied [HttpClient] installs the
     * [io.ktor.client.plugins.HttpTimeout] and
     * [io.ktor.client.plugins.compression.ContentEncoding] plugins. Native and JS send
     * uncompressed requests and should only advertise identity encoding.
     */
    public var httpClient: HttpClient?
}

internal class OtlpHttpExporterConfig : OtlpHttpExporterConfigDsl {
    override var endpoint: String = DEFAULT_OTLP_HTTP_ENDPOINT
        set(value) {
            field = value
            endpointConfigured = true
        }
    internal var endpointConfigured: Boolean = false
    override var headers: suspend () -> Map<String, String> = { emptyMap() }
    override var compression: OtlpHttpCompression = OtlpHttpCompression.GZIP
        set(value) {
            field = value
            compressionConfigured = true
        }
    internal var compressionConfigured: Boolean = false
    override var timeoutMs: Long = EXPORT_REQUEST_TIMEOUT_MS
    override var maxRequestBodyBytes: Int = DEFAULT_MAX_REQUEST_BODY_BYTES
    override var maxResponseBodyBytes: Int = DEFAULT_MAX_RESPONSE_BODY_BYTES
    override var maxConcurrentRequests: Int = DEFAULT_OTLP_HTTP_MAX_CONCURRENT_REQUESTS
    override var httpClientEngine: HttpClientEngine? = null
    override var httpClient: HttpClient? = null
    internal var sdkOwnedEngine: HttpClientEngine? = null
}

internal fun buildOtlpHttpConfig(
    sdkErrorHandler: SdkErrorHandler,
    signal: OtlpEndpoint,
    getEnvVar: (String) -> String? = ::getEnvVarValue,
    block: (OtlpHttpExporterConfigDsl.() -> Unit)?,
): OtlpHttpConfig {
    val config = OtlpHttpExporterConfig()
    if (block != null) {
        sdkErrorHandler.guard("Failed to apply OTLP HTTP exporter config, continuing with partial config") {
            config.block()
        }
    }
    return buildOtlpHttpConfig(
        sdkErrorHandler = sdkErrorHandler,
        signal = signal,
        config = config,
        getEnvVar = getEnvVar,
    )
}

internal fun buildOtlpHttpConfig(
    sdkErrorHandler: SdkErrorHandler,
    signal: OtlpEndpoint,
    config: OtlpHttpExporterConfig,
    getEnvVar: (String) -> String? = ::getEnvVarValue,
): OtlpHttpConfig {
    val signalEndpoint = if (config.endpointConfigured) {
        null
    } else {
        readNonBlankEnvVar(
            "OTEL_EXPORTER_OTLP_${signal.name.uppercase()}_ENDPOINT",
            getEnvVar,
        )
    }
    val envEndpoint = if (config.endpointConfigured || signalEndpoint != null) {
        null
    } else {
        readNonBlankEnvVar("OTEL_EXPORTER_OTLP_ENDPOINT", getEnvVar)
    }
    val endpoint = validateOrUseDefault(
        sdkErrorHandler = sdkErrorHandler,
        api = "OtlpHttpExporterConfig",
        configParameterName = "endpoint",
        value = if (config.endpointConfigured) {
            config.endpoint
        } else {
            envEndpoint ?: config.endpoint
        },
        default = DEFAULT_OTLP_HTTP_ENDPOINT,
    ) { it.isNotBlank() }
    val timeoutMs = validateOrUseDefault(
        sdkErrorHandler = sdkErrorHandler,
        api = "OtlpHttpExporterConfig",
        configParameterName = "timeoutMs",
        value = config.timeoutMs,
        default = EXPORT_REQUEST_TIMEOUT_MS,
    ) { it >= 0 }
    val maxRequestBodyBytes = validateOrUseDefault(
        sdkErrorHandler = sdkErrorHandler,
        api = "OtlpHttpExporterConfig",
        configParameterName = "maxRequestBodyBytes",
        value = config.maxRequestBodyBytes,
        default = DEFAULT_MAX_REQUEST_BODY_BYTES,
    ) { it > 0 }
    val maxResponseBodyBytes = validateOrUseDefault(
        sdkErrorHandler = sdkErrorHandler,
        api = "OtlpHttpExporterConfig",
        configParameterName = "maxResponseBodyBytes",
        value = config.maxResponseBodyBytes,
        default = DEFAULT_MAX_RESPONSE_BODY_BYTES,
    ) { it > 0 }
    val maxConcurrentRequests = validateOrUseDefault(
        sdkErrorHandler = sdkErrorHandler,
        api = "OtlpHttpExporterConfig",
        configParameterName = "maxConcurrentRequests",
        value = config.maxConcurrentRequests,
        default = DEFAULT_OTLP_HTTP_MAX_CONCURRENT_REQUESTS,
    ) { it in 1..MAX_QUEUE_ENTRIES }
    return OtlpHttpConfig(
        httpConfig = OtlpHttpClientConfig(
            baseUrl = endpoint,
            signalEndpoint = signalEndpoint,
            headers = config.headers,
            timeoutMs = timeoutMs,
            maxRequestBodyBytes = maxRequestBodyBytes,
            maxResponseBodyBytes = maxResponseBodyBytes,
            suppliedClient = config.httpClient,
            engine = config.httpClientEngine,
            sdkOwnedEngine = config.sdkOwnedEngine,
            compression = resolveCompression(config, signal, getEnvVar, sdkErrorHandler),
        ),
        exporterSettings = OtlpHttpExporterSettings(maxConcurrentRequests),
    )
}

internal fun createOtlpHttpClient(
    sdkErrorHandler: SdkErrorHandler,
    config: OtlpHttpConfig,
): OtlpClient {
    val httpConfig = config.httpConfig
    val suppliedClient = httpConfig.suppliedClient
    val engine = httpConfig.engine
    val sdkOwnedEngine = httpConfig.sdkOwnedEngine
    val ownsEngine = sdkOwnedEngine != null && sdkOwnedEngine === engine
    if (sdkOwnedEngine != null && (suppliedClient != null || !ownsEngine)) {
        sdkErrorHandler.sdkGuard("Failed to close unused OTLP HTTP engine") { sdkOwnedEngine.close() }
    }
    val transport = if (suppliedClient != null) {
        KtorOtlpHttpTransport(suppliedClient, httpConfig.compression, httpConfig.maxResponseBodyBytes)
    } else {
        KtorOtlpHttpTransport(
            HttpClientRegistry.lease(
                engine = engine,
                requestTimeoutMs = if (httpConfig.timeoutMs == 0L) {
                    INFINITE_TIMEOUT_MS
                } else {
                    httpConfig.timeoutMs
                },
                ownsEngine = ownsEngine,
            ),
            httpConfig.compression,
            httpConfig.maxResponseBodyBytes,
        )
    }
    return OtlpClient(
        baseUrl = httpConfig.baseUrl,
        transport = transport,
        sdkErrorHandler = sdkErrorHandler,
        signalEndpoint = httpConfig.signalEndpoint,
        headers = httpConfig.headers,
        headersTimeoutMs = httpConfig.timeoutMs,
        maxRequestBodyBytes = httpConfig.maxRequestBodyBytes,
        maxResponseBodyBytes = httpConfig.maxResponseBodyBytes,
    )
}

internal fun createOtlpHttpClient(
    sdkErrorHandler: SdkErrorHandler,
    signal: OtlpEndpoint,
    getEnvVar: (String) -> String? = ::getEnvVarValue,
    block: (OtlpHttpExporterConfigDsl.() -> Unit)?,
): OtlpClient = createOtlpHttpClient(
    sdkErrorHandler,
    buildOtlpHttpConfig(sdkErrorHandler, signal, getEnvVar, block),
)

private fun readNonBlankEnvVar(name: String, getEnvVar: (String) -> String?): String? = try {
    getEnvVar(name)?.takeUnless { it.isBlank() }
} catch (_: Throwable) {
    null
}

private fun resolveCompression(
    config: OtlpHttpExporterConfig,
    signal: OtlpEndpoint,
    getEnvVar: (String) -> String?,
    sdkErrorHandler: SdkErrorHandler,
): OtlpHttpCompression {
    if (config.compressionConfigured) {
        return config.compression
    }
    val raw = readNonBlankEnvVar("OTEL_EXPORTER_OTLP_${signal.name.uppercase()}_COMPRESSION", getEnvVar)
        ?: readNonBlankEnvVar("OTEL_EXPORTER_OTLP_COMPRESSION", getEnvVar)
        ?: return config.compression
    val value = validateOrUseDefault(
        sdkErrorHandler = sdkErrorHandler,
        api = "OtlpHttpExporterConfig",
        configParameterName = "compression",
        value = raw.trim().lowercase(),
        default = "gzip",
    ) { it == "gzip" || it == "none" }
    return if (value == "none") {
        OtlpHttpCompression.NONE
    } else {
        OtlpHttpCompression.GZIP
    }
}
