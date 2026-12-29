package io.opentelemetry.example.app

import io.opentelemetry.kotlin.ExperimentalApi
import io.opentelemetry.kotlin.OpenTelemetrySdk
import io.opentelemetry.kotlin.error.SdkErrorHandler
import io.opentelemetry.kotlin.init.OpenTelemetryConfigDsl

/**
 * Initializes the OpenTelemetry SDK. Telemetry is exported to [url] via OTLP/HTTP. The SDK reports
 * its own errors to [sdkErrorHandler], or to the platform log if it is null.
 */
@OptIn(ExperimentalApi::class)
fun initializeOtelSdk(
    url: String = AppConfig.url,
    sdkErrorHandler: SdkErrorHandler? = null,
): OpenTelemetrySdk {
    val config: OpenTelemetryConfigDsl.() -> Unit = {
        serviceName = AppConfig.SERVICE_NAME
        if (sdkErrorHandler != null) {
            errorHandler(sdkErrorHandler)
        }
        tracerProvider {
            export { createSpanProcessor(url) }
        }
        loggerProvider {
            export { createLogRecordProcessor(url) }
        }
    }
    return createPlatformOpenTelemetry(AppConfig.sdkMode, config)
}
