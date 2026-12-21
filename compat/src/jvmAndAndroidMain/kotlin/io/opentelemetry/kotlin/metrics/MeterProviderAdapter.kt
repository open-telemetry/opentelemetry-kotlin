package io.opentelemetry.kotlin.metrics

import io.opentelemetry.kotlin.COMPAT_DEFAULT_TIMEOUT_MS
import io.opentelemetry.kotlin.ExperimentalApi
import io.opentelemetry.kotlin.InstrumentationScopeInfo
import io.opentelemetry.kotlin.NoopOpenTelemetry
import io.opentelemetry.kotlin.ThreadSafe
import io.opentelemetry.kotlin.aliases.OtelJavaMeterProvider
import io.opentelemetry.kotlin.aliases.OtelJavaSdkMeterProvider
import io.opentelemetry.kotlin.attributes.AttributesMutator
import io.opentelemetry.kotlin.awaitOperationResultCode
import io.opentelemetry.kotlin.error.SdkErrorHandler
import io.opentelemetry.kotlin.error.guardOrDefault
import io.opentelemetry.kotlin.error.guardOrDefaultSuspend
import io.opentelemetry.kotlin.error.sdkGuardOrDefault
import io.opentelemetry.kotlin.error.userCode
import io.opentelemetry.kotlin.export.MutableShutdownState
import io.opentelemetry.kotlin.export.OperationResultCode
import io.opentelemetry.kotlin.export.TelemetryCloseable
import io.opentelemetry.kotlin.scope.scopeCacheKey
import java.util.concurrent.ConcurrentHashMap

@ThreadSafe
@OptIn(ExperimentalApi::class)
internal class MeterProviderAdapter(
    internal val impl: OtelJavaMeterProvider,
    private val sdkErrorHandler: SdkErrorHandler,
    private val timeoutMs: Long = COMPAT_DEFAULT_TIMEOUT_MS,
    private val meterConfigurator: MeterConfigurator? = null,
) : MeterProvider, TelemetryCloseable {

    private val map = ConcurrentHashMap<InstrumentationScopeInfo, Meter>()
    private val noopMeter = NoopOpenTelemetry.meterProvider.getMeter("")
    private val shutdownState = MutableShutdownState()

    override fun getMeter(
        name: String,
        version: String?,
        schemaUrl: String?,
        attributes: (AttributesMutator.() -> Unit)?,
    ): Meter = sdkErrorHandler.sdkGuardOrDefault(noopMeter, "MeterProvider.getMeter failed") {
        shutdownState.ifActiveOrElse(noopMeter) {
            val key = userCode { scopeCacheKey(name, version, schemaUrl, attributes) }
            map.getOrPut(key) {
                val enabled = sdkErrorHandler.guardOrDefault(true, "Failed to compute meter config, using default") {
                    meterConfigurator?.meterConfig(key)?.enabled ?: true
                }
                if (!enabled) return@getOrPut noopMeter
                val builder = impl.meterBuilder(name)
                schemaUrl?.let(builder::setSchemaUrl)
                version?.let(builder::setInstrumentationVersion)
                MeterAdapter(builder.build(), sdkErrorHandler)
            }
        }
    }

    override suspend fun forceFlush(): OperationResultCode = when (impl) {
        is OtelJavaSdkMeterProvider -> sdkErrorHandler.guardOrDefaultSuspend(
            OperationResultCode.Failure,
            "MeterProvider.forceFlush failed",
        ) {
            awaitOperationResultCode(timeoutMs) { impl.forceFlush() }
        }
        else -> OperationResultCode.Success
    }

    override suspend fun shutdown(): OperationResultCode {
        shutdownState.shutdownNow()
        return when (impl) {
            is OtelJavaSdkMeterProvider -> sdkErrorHandler.guardOrDefaultSuspend(
                OperationResultCode.Failure,
                "MeterProvider.shutdown failed",
            ) {
                awaitOperationResultCode(timeoutMs) { impl.shutdown() }
            }
            else -> OperationResultCode.Success
        }
    }
}
