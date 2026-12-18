package io.opentelemetry.kotlin

import io.opentelemetry.kotlin.aliases.OtelJavaLoggerProvider
import io.opentelemetry.kotlin.aliases.OtelJavaMeterProvider
import io.opentelemetry.kotlin.aliases.OtelJavaOpenTelemetry
import io.opentelemetry.kotlin.aliases.OtelJavaOpenTelemetrySdk
import io.opentelemetry.kotlin.aliases.OtelJavaTracerProvider
import io.opentelemetry.kotlin.config.ConfigProvider
import io.opentelemetry.kotlin.error.SdkErrorHandler
import io.opentelemetry.kotlin.export.MutableShutdownState
import io.opentelemetry.kotlin.export.OperationResultCode
import io.opentelemetry.kotlin.export.TelemetryCloseable
import io.opentelemetry.kotlin.export.batchExportOperationConcurrent
import io.opentelemetry.kotlin.logging.LoggerProvider
import io.opentelemetry.kotlin.logging.LoggerProviderAdapter
import io.opentelemetry.kotlin.metrics.MeterProvider
import io.opentelemetry.kotlin.metrics.MeterProviderAdapter
import io.opentelemetry.kotlin.propagation.TextMapPropagator
import io.opentelemetry.kotlin.propagation.guarded
import io.opentelemetry.kotlin.propagation.toOtelKotlinTextMapPropagator
import io.opentelemetry.kotlin.tracing.TracerProvider
import io.opentelemetry.kotlin.tracing.TracerProviderAdapter

internal class CompatOpenTelemetryImpl(
    internal val javaOpenTelemetry: OtelJavaOpenTelemetry,
    override val clock: Clock,
    internal val sdkErrorHandler: SdkErrorHandler,
    private val processWideState: CompatProcessWideState? = null,
    private val timeoutMs: Long = COMPAT_DEFAULT_TIMEOUT_MS,
) : OpenTelemetrySdk {

    override val tracerProvider: TracerProvider =
        TracerProviderAdapter(javaOpenTelemetry.unobfuscatedTracerProvider(), sdkErrorHandler, timeoutMs)
    override val loggerProvider: LoggerProvider =
        LoggerProviderAdapter(javaOpenTelemetry.unobfuscatedLoggerProvider(), sdkErrorHandler, timeoutMs)
    override val meterProvider: MeterProvider =
        MeterProviderAdapter(javaOpenTelemetry.unobfuscatedMeterProvider(), sdkErrorHandler, timeoutMs)
    override val propagator: TextMapPropagator =
        javaOpenTelemetry.propagators.textMapPropagator.toOtelKotlinTextMapPropagator().guarded(sdkErrorHandler)

    // TODO: delegate to opentelemetry-java once it ships the Instrumentation Configuration API.
    override val configProvider: ConfigProvider = NoopOpenTelemetry.configProvider

    private val shutdownState: MutableShutdownState = MutableShutdownState()

    private val closeables = listOfNotNull(
        tracerProvider as? TelemetryCloseable,
        loggerProvider as? TelemetryCloseable,
        meterProvider as? TelemetryCloseable,
    )

    override suspend fun forceFlush(): OperationResultCode = when {
        shutdownState.isShutdown -> OperationResultCode.Success
        else -> batchExportOperationConcurrent(closeables, sdkErrorHandler, timeoutMs, TelemetryCloseable::forceFlush)
    }

    override suspend fun shutdown(): OperationResultCode = shutdownState.shutdown(timeoutMs) {
        try {
            batchExportOperationConcurrent(closeables, sdkErrorHandler, timeoutMs, TelemetryCloseable::shutdown)
        } finally {
            processWideState?.release()
        }
    }
}

/**
 * [OtelJavaOpenTelemetrySdk] hides its SDK providers behind obfuscated wrappers, which prevents
 * the adapters from delegating flush/shutdown to them. These functions return the SDK providers
 * where they are available.
 */
private fun OtelJavaOpenTelemetry.unobfuscatedTracerProvider(): OtelJavaTracerProvider = when (this) {
    is OtelJavaOpenTelemetrySdk -> sdkTracerProvider
    else -> tracerProvider
}

private fun OtelJavaOpenTelemetry.unobfuscatedLoggerProvider(): OtelJavaLoggerProvider = when (this) {
    is OtelJavaOpenTelemetrySdk -> sdkLoggerProvider
    else -> logsBridge
}

private fun OtelJavaOpenTelemetry.unobfuscatedMeterProvider(): OtelJavaMeterProvider = when (this) {
    is OtelJavaOpenTelemetrySdk -> sdkMeterProvider
    else -> meterProvider
}
