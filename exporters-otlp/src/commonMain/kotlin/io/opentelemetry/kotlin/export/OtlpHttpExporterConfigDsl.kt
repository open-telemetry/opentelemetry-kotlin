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
     */
    public var headers: suspend () -> Map<String, String>

    /**
     * HTTP request timeout in milliseconds. Defaults to 10 seconds.
     * Also bounds how long [headers] may take, after which the export is sent without them.
     * The request timeout is ignored when [httpClient] is set.
     */
    public var timeoutMs: Long

    /**
     * Maximum encoded request body size in bytes before compression. Defaults to 64 MiB.
     * Larger requests are discarded without sending or retrying, and reported to [SdkErrorHandler].
     * Must be positive; invalid values are reported and replaced with the default.
     */
    public var maxRequestBodyBytes: Int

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
    override var timeoutMs: Long = EXPORT_REQUEST_TIMEOUT_MS
    override var maxRequestBodyBytes: Int = DEFAULT_MAX_REQUEST_BODY_BYTES
    override var httpClientEngine: HttpClientEngine? = null
    override var httpClient: HttpClient? = null
    internal var sdkOwnedEngine: HttpClientEngine? = null
}

internal fun createOtlpHttpClient(
    sdkErrorHandler: SdkErrorHandler,
    signal: OtlpEndpoint,
    getEnvVar: (String) -> String? = ::getEnvVarValue,
    block: (OtlpHttpExporterConfigDsl.() -> Unit)?,
): OtlpClient {
    val config = OtlpHttpExporterConfig()
    if (block != null) {
        sdkErrorHandler.guard("Failed to apply OTLP HTTP exporter config, continuing with partial config") {
            config.block()
        }
    }
    return createOtlpHttpClient(
        sdkErrorHandler = sdkErrorHandler,
        signal = signal,
        config = config,
        getEnvVar = getEnvVar,
    )
}

internal fun createOtlpHttpClient(
    sdkErrorHandler: SdkErrorHandler,
    signal: OtlpEndpoint,
    config: OtlpHttpExporterConfig,
    getEnvVar: (String) -> String? = ::getEnvVarValue,
): OtlpClient {
    val signalEndpoint = if (config.endpointConfigured) {
        null
    } else {
        readEndpointEnvVar(
            "OTEL_EXPORTER_OTLP_${signal.name.uppercase()}_ENDPOINT",
            getEnvVar,
        )
    }
    val envEndpoint = if (config.endpointConfigured || signalEndpoint != null) {
        null
    } else {
        readEndpointEnvVar("OTEL_EXPORTER_OTLP_ENDPOINT", getEnvVar)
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
    val suppliedClient = config.httpClient
    val engine = config.httpClientEngine
    val sdkOwnedEngine = config.sdkOwnedEngine.also { config.sdkOwnedEngine = null }
    val ownsEngine = sdkOwnedEngine != null && sdkOwnedEngine === engine
    if (sdkOwnedEngine != null && (suppliedClient != null || !ownsEngine)) {
        sdkErrorHandler.sdkGuard("Failed to close unused OTLP HTTP engine") { sdkOwnedEngine.close() }
    }
    val httpClientLease = if (suppliedClient == null) {
        HttpClientRegistry.lease(
            engine = engine,
            requestTimeoutMs = if (timeoutMs == 0L) {
                INFINITE_TIMEOUT_MS
            } else {
                timeoutMs
            },
            ownsEngine = ownsEngine,
        )
    } else {
        null
    }
    return OtlpClient(
        baseUrl = endpoint,
        httpClient = suppliedClient ?: checkNotNull(httpClientLease).client,
        sdkErrorHandler = sdkErrorHandler,
        signalEndpoint = signalEndpoint,
        headers = config.headers,
        httpClientLease = httpClientLease,
        headersTimeoutMs = timeoutMs,
        maxRequestBodyBytes = maxRequestBodyBytes,
    )
}

private fun readEndpointEnvVar(name: String, getEnvVar: (String) -> String?): String? = try {
    getEnvVar(name)?.takeUnless { it.isBlank() }
} catch (_: Throwable) {
    null
}
