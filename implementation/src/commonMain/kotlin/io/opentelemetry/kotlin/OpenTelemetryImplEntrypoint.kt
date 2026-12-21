package io.opentelemetry.kotlin

import io.opentelemetry.kotlin.behavior.AttributeLimitsBehavior
import io.opentelemetry.kotlin.behavior.OpenTelemetryBehavior
import io.opentelemetry.kotlin.behavior.logging.LogRecordLimitsBehavior
import io.opentelemetry.kotlin.behavior.toMinimumSdkErrorSeverity
import io.opentelemetry.kotlin.behavior.tracing.SpanLimitsBehavior
import io.opentelemetry.kotlin.config.ConfigProviderImpl
import io.opentelemetry.kotlin.error.SdkError
import io.opentelemetry.kotlin.error.SdkErrorHandler
import io.opentelemetry.kotlin.error.SdkErrorSeverity
import io.opentelemetry.kotlin.error.guard
import io.opentelemetry.kotlin.factory.ResourceFactoryImpl
import io.opentelemetry.kotlin.init.OpenTelemetryConfigDsl
import io.opentelemetry.kotlin.init.OpenTelemetryConfigImpl
import io.opentelemetry.kotlin.init.SdkConfigFactory
import io.opentelemetry.kotlin.init.defaultBehaviorReader
import io.opentelemetry.kotlin.logging.LoggerProviderImpl
import io.opentelemetry.kotlin.metrics.MeterProviderImpl
import io.opentelemetry.kotlin.propagation.toTextMapPropagator
import io.opentelemetry.kotlin.tracing.TracerProviderImpl

/**
 * Constructs an [OpenTelemetrySdk] instance that uses the opentelemetry-kotlin implementation.
 *
 * The caller owns the returned instance and should call [OpenTelemetrySdk.shutdown] when telemetry
 * is no longer needed.
 */
@ExperimentalApi
public fun createOpenTelemetry(

    /**
     * Defines configuration for OpenTelemetry.
     */
    config: (OpenTelemetryConfigDsl.() -> Unit)? = null
): OpenTelemetrySdk {
    val cfg = OpenTelemetryConfigImpl()
    if (config != null) {
        cfg.sdkErrorHandler.guard("Failed to apply OpenTelemetry config, continuing with partial config") {
            cfg.config()
        }
    }
    val clock = cfg.clock
    val resourceFactory = ResourceFactoryImpl(cfg.sdkErrorHandler)
    val behaviorReader = defaultBehaviorReader(
        sdkErrorHandler = cfg.sdkErrorHandler,
        declarativeConfigReader = cfg.declarativeConfigReader,
    )
    val configFilePath = cfg.configFilePath
    val behavior = behaviorReader.read(configFilePath = configFilePath, dsl = cfg::toBehavior)

    cfg.minimumErrorSeverity = (behavior.logLevel ?: OpenTelemetryBehavior.DEFAULT_LOG_LEVEL).toMinimumSdkErrorSeverity()

    // Disabling the SDK has no effect on propagators, so resolve the propagator first.
    val propagator = behavior.propagator.toTextMapPropagator(cfg.sdkErrorHandler)
    if (behavior.disabled == true) {
        return disabledOpenTelemetrySdk(propagator.takeIf { behavior.propagator != null })
    }

    // configFactory is legacy - use behavior to control SDK functionality instead
    val configFactory = SdkConfigFactory(cfg, behavior, resourceFactory)
    val idGenerator = configFactory.idGenerator

    val tracingConfig = configFactory.generateTracingConfig()
    val loggingConfig = configFactory.generateLoggingConfig()
    val metricsConfig = configFactory.generateMetricsConfig()

    return OpenTelemetryImpl(
        tracerProvider = TracerProviderImpl(
            clock = cfg.clock,
            tracingConfig = tracingConfig,
            idGenerator = idGenerator,
            attributeLimits = behavior.attributeLimits ?: AttributeLimitsBehavior(),
            spanLimits = behavior.tracerProvider?.spanLimits ?: SpanLimitsBehavior(),
        ),
        loggerProvider = LoggerProviderImpl(
            clock = cfg.clock,
            loggingConfig = loggingConfig,
            attributeLimits = behavior.attributeLimits ?: AttributeLimitsBehavior(),
            logRecordLimits = behavior.loggerProvider?.logRecordLimits ?: LogRecordLimitsBehavior(),
        ),
        meterProvider = MeterProviderImpl(
            metricsConfig = metricsConfig,
            attributeLimits = behavior.attributeLimits ?: AttributeLimitsBehavior()
        ),
        configProvider = ConfigProviderImpl { behaviorReader.readInstrumentation(configFilePath) },
        clock = cfg.clock,
        propagator = propagator,
        processWideState = registerProcessWideState(cfg),
        timeoutMs = cfg.shutdownTimeoutMs,
        sdkErrorHandler = cfg.sdkErrorHandler,
    )
}

private fun registerProcessWideState(cfg: OpenTelemetryConfigImpl): ProcessWideSdkRegistry.Registration {
    val contextConfig = cfg.contextConfig
    val storage = contextConfig.generateStorage(cfg.sdkErrorHandler)
    val registration = ProcessWideSdkRegistry.register(storage, cfg.sdkErrorHandler)
    if (registration.installedStorage == null && contextConfig.explicitlyConfigured) {
        cfg.sdkErrorHandler.reportStorageAlreadyInstalled()
    }
    return registration
}

private fun SdkErrorHandler.reportStorageAlreadyInstalled() {
    onError(
        SdkError.ApiMisuse(
            api = "context",
            message = "A CurrentContextStorage is already installed for this process, so the " +
                "configured storage is ignored and the installed one is used instead.",
            severity = SdkErrorSeverity.WARNING,
        )
    )
}
