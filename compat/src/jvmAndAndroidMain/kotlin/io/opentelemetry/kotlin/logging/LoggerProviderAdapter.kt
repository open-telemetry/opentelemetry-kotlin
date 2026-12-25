package io.opentelemetry.kotlin.logging

import io.opentelemetry.kotlin.COMPAT_DEFAULT_TIMEOUT_MS
import io.opentelemetry.kotlin.ExperimentalApi
import io.opentelemetry.kotlin.InstrumentationScopeInfo
import io.opentelemetry.kotlin.NoopOpenTelemetry
import io.opentelemetry.kotlin.aliases.OtelJavaLoggerProvider
import io.opentelemetry.kotlin.aliases.OtelJavaSdkLoggerProvider
import io.opentelemetry.kotlin.attributes.AttributesMutator
import io.opentelemetry.kotlin.awaitOperationResultCode
import io.opentelemetry.kotlin.context.Context
import io.opentelemetry.kotlin.error.SdkErrorHandler
import io.opentelemetry.kotlin.error.guardOrDefault
import io.opentelemetry.kotlin.error.guardOrDefaultSuspend
import io.opentelemetry.kotlin.error.sdkGuardOrDefault
import io.opentelemetry.kotlin.error.userCode
import io.opentelemetry.kotlin.export.OperationResultCode
import io.opentelemetry.kotlin.export.TelemetryCloseable
import io.opentelemetry.kotlin.logging.export.LogRecordProcessor
import io.opentelemetry.kotlin.scope.scopeCacheKey
import java.util.concurrent.ConcurrentHashMap

@OptIn(ExperimentalApi::class)
internal class LoggerProviderAdapter(
    private val impl: OtelJavaLoggerProvider,
    private val sdkErrorHandler: SdkErrorHandler,
    private val timeoutMs: Long = COMPAT_DEFAULT_TIMEOUT_MS,
    private val processor: LogRecordProcessor? = null,
) : LoggerProvider, TelemetryCloseable {

    private val map = ConcurrentHashMap<InstrumentationScopeInfo, LoggerAdapter>()
    private val noopLogger = NoopOpenTelemetry.loggerProvider.getLogger("")

    override fun getLogger(
        name: String,
        version: String?,
        schemaUrl: String?,
        attributes: (AttributesMutator.() -> Unit)?
    ): Logger = sdkErrorHandler.sdkGuardOrDefault(noopLogger, "LoggerProvider.getLogger failed") {
        val key = userCode { scopeCacheKey(name, version, schemaUrl, attributes) }
        map.getOrPut(key) {
            val builder = impl.loggerBuilder(name)

            if (schemaUrl != null) {
                builder.setSchemaUrl(schemaUrl)
            }
            if (version != null) {
                builder.setInstrumentationVersion(version)
            }
            LoggerAdapter(builder.build(), sdkErrorHandler) { context, severityNumber, eventName ->
                sdkErrorHandler.guardOrDefault(true, "LogRecordProcessor.enabled failed") {
                    processor?.enabled(context ?: Context.current(), key, severityNumber, eventName) ?: true
                }
            }
        }
    }

    override suspend fun forceFlush(): OperationResultCode = when (impl) {
        is OtelJavaSdkLoggerProvider -> sdkErrorHandler.guardOrDefaultSuspend(
            OperationResultCode.Failure,
            "LoggerProvider.forceFlush failed",
        ) {
            awaitOperationResultCode(timeoutMs) { impl.forceFlush() }
        }
        else -> OperationResultCode.Failure
    }

    override suspend fun shutdown(): OperationResultCode = when (impl) {
        is OtelJavaSdkLoggerProvider -> sdkErrorHandler.guardOrDefaultSuspend(
            OperationResultCode.Failure,
            "LoggerProvider.shutdown failed",
        ) {
            awaitOperationResultCode(timeoutMs) { impl.shutdown() }
        }
        else -> OperationResultCode.Failure
    }
}
