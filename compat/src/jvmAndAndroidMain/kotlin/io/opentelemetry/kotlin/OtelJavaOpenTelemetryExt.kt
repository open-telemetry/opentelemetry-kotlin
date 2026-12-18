package io.opentelemetry.kotlin

import io.opentelemetry.kotlin.aliases.OtelJavaClock
import io.opentelemetry.kotlin.aliases.OtelJavaOpenTelemetry
import io.opentelemetry.kotlin.clock.ClockAdapter
import io.opentelemetry.kotlin.error.GuardedSdkErrorHandler
import io.opentelemetry.kotlin.error.PlatformSdkErrorHandler
import io.opentelemetry.kotlin.error.SdkErrorHandler

/**
 * Constructs an [OpenTelemetrySdk] instance that exposes OpenTelemetry as a Kotlin API.
 * Callers must pass a reference to an OpenTelemetry Java SDK instance. Under the hood calls to the
 * Kotlin API will be delegated to the Java SDK implementation.
 *
 * This function is useful if you have existing OpenTelemetry Java SDK code that you don't want
 * to/can't rewrite, but still wish to use the Kotlin API for new code. It is permitted to call
 * both the Kotlin and Java APIs throughout the lifecycle of your application, although it would
 * generally be encouraged to migrate to [createCompatOpenTelemetry] as a long-term goal.
 *
 * The returned instance stores the current context in opentelemetry-java's `ContextStorage`, so the
 * Kotlin and Java APIs share one current context. Errors that `:api` reports go to [sdkErrorHandler]
 * unless another SDK already receives them. Calling [OpenTelemetrySdk.shutdown] shuts down the Java
 * SDK's providers and releases that process-wide state.
 *
 * @param clock the clock used to timestamp telemetry created via the Kotlin API.
 * @param sdkErrorHandler receives errors raised while delegating to the Java SDK, such as
 * exceptions thrown when flushing or shutting down its providers. Defaults to [PlatformSdkErrorHandler].
 */
@ExperimentalApi
public fun OtelJavaOpenTelemetry.toOtelKotlinApi(
    clock: Clock = ClockAdapter(OtelJavaClock.getDefault()),
    sdkErrorHandler: SdkErrorHandler = PlatformSdkErrorHandler,
): OpenTelemetrySdk {
    val errorHandler = GuardedSdkErrorHandler(sdkErrorHandler)
    val processWideState = claimCompatProcessWideState("toOtelKotlinApi", errorHandler)
    return CompatOpenTelemetryImpl(
        javaOpenTelemetry = this,
        clock = clock,
        sdkErrorHandler = errorHandler,
        processWideState = processWideState,
    )
}
