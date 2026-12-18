package io.opentelemetry.kotlin.init

import io.opentelemetry.kotlin.aliases.OtelJavaSdkLoggerProvider
import io.opentelemetry.kotlin.aliases.OtelJavaSdkMeterProvider
import io.opentelemetry.kotlin.aliases.OtelJavaSdkTracerProvider
import io.opentelemetry.kotlin.error.NoopSdkErrorHandler
import io.opentelemetry.kotlin.error.SdkErrorHandler
import io.opentelemetry.kotlin.logging.LoggerProviderAdapter
import io.opentelemetry.kotlin.metrics.MeterProviderAdapter
import io.opentelemetry.kotlin.tracing.TracerProviderAdapter

internal fun OtelJavaSdkTracerProvider.toKotlinProvider(
    sdkErrorHandler: SdkErrorHandler = NoopSdkErrorHandler,
): TracerProviderAdapter = TracerProviderAdapter(this, sdkErrorHandler)

internal fun OtelJavaSdkLoggerProvider.toKotlinProvider(
    sdkErrorHandler: SdkErrorHandler = NoopSdkErrorHandler,
): LoggerProviderAdapter = LoggerProviderAdapter(this, sdkErrorHandler)

internal fun OtelJavaSdkMeterProvider.toKotlinProvider(
    sdkErrorHandler: SdkErrorHandler = NoopSdkErrorHandler,
): MeterProviderAdapter = MeterProviderAdapter(this, sdkErrorHandler)
