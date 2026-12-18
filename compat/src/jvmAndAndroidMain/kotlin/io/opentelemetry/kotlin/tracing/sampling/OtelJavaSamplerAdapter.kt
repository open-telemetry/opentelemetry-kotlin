package io.opentelemetry.kotlin.tracing.sampling

import io.opentelemetry.kotlin.COMPAT_DEFAULT_TIMEOUT_MS
import io.opentelemetry.kotlin.aliases.OtelJavaAttributes
import io.opentelemetry.kotlin.aliases.OtelJavaCompletableResultCode
import io.opentelemetry.kotlin.aliases.OtelJavaContext
import io.opentelemetry.kotlin.aliases.OtelJavaLinkData
import io.opentelemetry.kotlin.aliases.OtelJavaSampler
import io.opentelemetry.kotlin.aliases.OtelJavaSamplingDecision
import io.opentelemetry.kotlin.aliases.OtelJavaSamplingResult
import io.opentelemetry.kotlin.aliases.OtelJavaSpanKind
import io.opentelemetry.kotlin.aliases.OtelJavaTraceState
import io.opentelemetry.kotlin.attributes.CompatAttributesModel
import io.opentelemetry.kotlin.attributes.attrsFromMap
import io.opentelemetry.kotlin.context.toOtelKotlinContext
import io.opentelemetry.kotlin.error.NoopSdkErrorHandler
import io.opentelemetry.kotlin.error.SdkErrorHandler
import io.opentelemetry.kotlin.error.guardOrDefault
import io.opentelemetry.kotlin.error.guardOrDefaultSuspend
import io.opentelemetry.kotlin.error.reportUserCodeError
import io.opentelemetry.kotlin.error.sdkGuardOrDefault
import io.opentelemetry.kotlin.error.userCode
import io.opentelemetry.kotlin.export.OperationResultCode
import io.opentelemetry.kotlin.export.telemetryExceptionHandler
import io.opentelemetry.kotlin.factory.hexToByteArray
import io.opentelemetry.kotlin.tracing.ext.toOtelJavaTraceState
import io.opentelemetry.kotlin.tracing.ext.toOtelKotlinSpanKind
import io.opentelemetry.kotlin.tracing.ext.toOtelKotlinSpanLink
import io.opentelemetry.kotlin.tracing.sampling.SamplingResult.Decision.DROP
import io.opentelemetry.kotlin.tracing.sampling.SamplingResult.Decision.RECORD_AND_SAMPLE
import io.opentelemetry.kotlin.tracing.sampling.SamplingResult.Decision.RECORD_ONLY
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicBoolean

internal class OtelJavaSamplerAdapter(
    internal val delegate: Sampler,
    private val sdkErrorHandler: SdkErrorHandler = NoopSdkErrorHandler,
    private val timeoutMsProvider: () -> Long = { COMPAT_DEFAULT_TIMEOUT_MS },
) : OtelJavaSampler {

    private val scope by lazy {
        CoroutineScope(SupervisorJob() + Dispatchers.Default + telemetryExceptionHandler("Sampler", sdkErrorHandler))
    }
    private val shutdownLock = Any()
    private var shutdownResult: OtelJavaCompletableResultCode? = null

    override fun shouldSample(
        parentContext: OtelJavaContext,
        traceId: String,
        name: String,
        spanKind: OtelJavaSpanKind,
        attributes: OtelJavaAttributes,
        parentLinks: List<OtelJavaLinkData>,
    ): OtelJavaSamplingResult = sdkErrorHandler.sdkGuardOrDefault(
        OtelJavaSamplingResult.drop(),
        "Sampler.shouldSample failed",
    ) {
        val ctx = parentContext.toOtelKotlinContext()
        val kind = spanKind.toOtelKotlinSpanKind()
        val attrs = CompatAttributesModel(attributes.toBuilder())
        val links = parentLinks.map { it.toOtelKotlinSpanLink() }
        val result = userCode { delegate.shouldSample(ctx, traceId.hexToByteArray(), name, kind, attrs, links) }

        val decision = when (userCode { result.decision }) {
            DROP -> OtelJavaSamplingDecision.DROP
            RECORD_ONLY -> OtelJavaSamplingDecision.RECORD_ONLY
            RECORD_AND_SAMPLE -> OtelJavaSamplingDecision.RECORD_AND_SAMPLE
        }
        val javaAttributes = attrsFromMap(userCode { result.attributes.attributes })
        val javaTraceState = userCode { result.traceState }.toOtelJavaTraceState()
        object : OtelJavaSamplingResult {
            override fun getDecision(): OtelJavaSamplingDecision = decision
            override fun getAttributes(): OtelJavaAttributes = javaAttributes
            override fun getUpdatedTraceState(parentTraceState: OtelJavaTraceState): OtelJavaTraceState =
                javaTraceState
        }
    }

    override fun getDescription(): String =
        sdkErrorHandler.guardOrDefault("Sampler", "Sampler.description failed") { delegate.description }

    override fun shutdown(): OtelJavaCompletableResultCode = synchronized(shutdownLock) {
        shutdownResult ?: run {
            val timeout = timeoutMsProvider()
            val result = OtelJavaCompletableResultCode()
            val completed = AtomicBoolean(false)
            val delegateJob = scope.launch {
                val code = sdkErrorHandler.guardOrDefaultSuspend(OperationResultCode.Failure, "Sampler.shutdown") {
                    delegate.shutdown()
                }
                if (completed.compareAndSet(false, true)) {
                    when (code) {
                        OperationResultCode.Success -> result.succeed()
                        else -> result.fail()
                    }
                }
            }
            val timeoutJob = scope.launch {
                delay(timeout)
                if (completed.compareAndSet(false, true)) {
                    sdkErrorHandler.reportUserCodeError(
                        IllegalStateException("Sampler.shutdown timed out after ${timeout}ms"),
                        "Sampler.shutdown",
                    )
                    result.fail()
                    delegateJob.cancel()
                }
            }
            result.whenComplete {
                timeoutJob.cancel()
                scope.cancel()
            }
            result.also { shutdownResult = it }
        }
    }
}
