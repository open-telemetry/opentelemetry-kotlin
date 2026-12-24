package io.opentelemetry.kotlin.tracing

import io.opentelemetry.kotlin.COMPAT_DEFAULT_TIMEOUT_MS
import io.opentelemetry.kotlin.ExperimentalApi
import io.opentelemetry.kotlin.InstrumentationScopeInfo
import io.opentelemetry.kotlin.NoopOpenTelemetry
import io.opentelemetry.kotlin.aliases.OtelJavaSdkTracerProvider
import io.opentelemetry.kotlin.aliases.OtelJavaTracerProvider
import io.opentelemetry.kotlin.attributes.AttributesMutator
import io.opentelemetry.kotlin.awaitOperationResultCode
import io.opentelemetry.kotlin.error.SdkErrorHandler
import io.opentelemetry.kotlin.error.guardOrDefaultSuspend
import io.opentelemetry.kotlin.error.sdkGuardOrDefault
import io.opentelemetry.kotlin.error.userCode
import io.opentelemetry.kotlin.export.MutableShutdownState
import io.opentelemetry.kotlin.export.OperationResultCode
import io.opentelemetry.kotlin.export.TelemetryCloseable
import io.opentelemetry.kotlin.scope.scopeCacheKey
import java.util.concurrent.ConcurrentHashMap

@OptIn(ExperimentalApi::class)
internal class TracerProviderAdapter(
    private val tracerProvider: OtelJavaTracerProvider,
    private val sdkErrorHandler: SdkErrorHandler,
    private val timeoutMs: Long = COMPAT_DEFAULT_TIMEOUT_MS,
) : TracerProvider, TelemetryCloseable {

    private val map = ConcurrentHashMap<InstrumentationScopeInfo, TracerAdapter>()
    private val noopTracer = NoopOpenTelemetry.tracerProvider.getTracer("")
    private val shutdownState = MutableShutdownState()

    override fun getTracer(
        name: String,
        version: String?,
        schemaUrl: String?,
        attributes: (AttributesMutator.() -> Unit)?
    ): Tracer = sdkErrorHandler.sdkGuardOrDefault(noopTracer, "TracerProvider.getTracer failed") {
        val key = userCode { scopeCacheKey(name, version, schemaUrl, attributes) }
        map.getOrPut(key) {
            val tracerBuilder = tracerProvider.tracerBuilder(name)

            schemaUrl?.let(tracerBuilder::setSchemaUrl)
            version?.let(tracerBuilder::setInstrumentationVersion)
            val tracer = tracerBuilder.build()
            TracerAdapter(tracer, sdkErrorHandler) { !shutdownState.isShutdown }
        }
    }

    override suspend fun forceFlush(): OperationResultCode = when (tracerProvider) {
        is OtelJavaSdkTracerProvider -> sdkErrorHandler.guardOrDefaultSuspend(
            OperationResultCode.Failure,
            "TracerProvider.forceFlush failed",
        ) {
            awaitOperationResultCode(timeoutMs) { tracerProvider.forceFlush() }
        }
        else -> OperationResultCode.Failure
    }

    override suspend fun shutdown(): OperationResultCode {
        shutdownState.shutdownNow()
        return when (tracerProvider) {
            is OtelJavaSdkTracerProvider -> sdkErrorHandler.guardOrDefaultSuspend(
                OperationResultCode.Failure,
                "TracerProvider.shutdown failed",
            ) {
                awaitOperationResultCode(timeoutMs) { tracerProvider.shutdown() }
            }
            else -> OperationResultCode.Failure
        }
    }
}
