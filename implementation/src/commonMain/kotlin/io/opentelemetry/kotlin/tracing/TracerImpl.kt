package io.opentelemetry.kotlin.tracing

import io.opentelemetry.kotlin.Clock
import io.opentelemetry.kotlin.InstrumentationScopeInfo
import io.opentelemetry.kotlin.ReportOnce
import io.opentelemetry.kotlin.attributes.EmptyAttributeContainer
import io.opentelemetry.kotlin.attributes.copyAttributes
import io.opentelemetry.kotlin.attributes.typedAttributesOrConvert
import io.opentelemetry.kotlin.context.Context
import io.opentelemetry.kotlin.context.currentContext
import io.opentelemetry.kotlin.context.rootContext
import io.opentelemetry.kotlin.error.SdkError
import io.opentelemetry.kotlin.error.SdkErrorHandler
import io.opentelemetry.kotlin.error.SdkErrorSeverity
import io.opentelemetry.kotlin.error.guard
import io.opentelemetry.kotlin.error.reportError
import io.opentelemetry.kotlin.error.sdkGuardOrDefault
import io.opentelemetry.kotlin.error.userCode
import io.opentelemetry.kotlin.export.ShutdownState
import io.opentelemetry.kotlin.factory.IdGenerator
import io.opentelemetry.kotlin.init.config.SpanLimitConfig
import io.opentelemetry.kotlin.propagation.utils.isValidTraceIdBytes
import io.opentelemetry.kotlin.resource.Resource
import io.opentelemetry.kotlin.tracing.export.SpanProcessor
import io.opentelemetry.kotlin.tracing.model.CreatedSpan
import io.opentelemetry.kotlin.tracing.model.ReadWriteSpanImpl
import io.opentelemetry.kotlin.tracing.model.SpanCreationCollector
import io.opentelemetry.kotlin.tracing.model.SpanModel
import io.opentelemetry.kotlin.tracing.sampling.AlwaysOnSampler
import io.opentelemetry.kotlin.tracing.sampling.Sampler
import io.opentelemetry.kotlin.tracing.sampling.SamplingResult

internal class TracerImpl(
    private val clock: Clock,
    private val processor: SpanProcessor?,
    private val idGenerator: IdGenerator,
    private val scope: InstrumentationScopeInfo,
    private val resource: Resource,
    private val spanLimitConfig: SpanLimitConfig,
    private val shutdownState: ShutdownState,
    private val sampler: Sampler = AlwaysOnSampler,
    private val sdkErrorHandler: SdkErrorHandler,
) : Tracer {

    private val propagatingNoopTracer = PropagatingNoopTracer(sdkErrorHandler)
    private val root = rootContext()
    private val invalidSpanContext = SpanContext.invalid
    private val invalidSpan = createNonRecordingSpan(invalidSpanContext)
    private val invalidSpanType = ReportOnce()

    override fun enabled(): Boolean =
        sdkErrorHandler.sdkGuardOrDefault(false, "Tracer.enabled failed") {
            !shutdownState.isShutdown && processor != null
        }

    override fun startSpan(
        name: String,
        parentContext: Context?,
        spanKind: SpanKind,
        startTimestamp: Long,
        spanType: String?,
        action: (SpanCreationAction.() -> Unit)?
    ): Span =
        sdkErrorHandler.sdkGuardOrDefault(invalidSpan, "Tracer.startSpan failed") {
            if (shutdownState.isShutdown) {
                return@sdkGuardOrDefault propagatingNoopTracer.startSpan(
                    name = name,
                    parentContext = parentContext,
                    spanKind = spanKind,
                    startTimestamp = startTimestamp,
                    spanType = spanType,
                    action = action,
                )
            }
            val ctx = parentContext ?: currentContext()

            val parentSpanContext = when (ctx) {
                root -> invalidSpanContext
                else -> ctx.span.spanContext
            }
            if (name.isBlank()) {
                // the name is required but the parent must not be dropped, so propagate it
                sdkErrorHandler.reportError(
                    SdkError.ApiMisuse(
                        api = "Tracer.startSpan",
                        message = "Span name must be non-empty",
                        severity = SdkErrorSeverity.WARNING,
                    )
                )
                return@sdkGuardOrDefault createNonRecordingSpan(parentSpanContext)
            }

            // only inherit parent trace ID if it matches the format
            val parentTraceIdBytes = parentSpanContext.traceIdBytes
            val inheritTraceId = parentSpanContext.isValid && parentTraceIdBytes.isValidTraceIdBytes()

            val traceIdBytes = when {
                inheritTraceId -> parentTraceIdBytes
                else -> userCode { idGenerator.generateTraceIdBytes() }
            }
            val randomTraceId = when {
                inheritTraceId -> parentSpanContext.traceFlags.isRandom
                else -> userCode { idGenerator.generatesRandomTraceIds }
            }
            val spanIdBytes = userCode { idGenerator.generateSpanIdBytes() }
            val validSpanType = validateSpanType(spanType)

            val collector = action?.let { block ->
                SpanCreationCollector(spanLimitConfig, sdkErrorHandler).also {
                    sdkErrorHandler.guard("SpanCreationAction failed") { block(it) }
                }
            }

            val result = userCode {
                sampler.shouldSample(
                    context = ctx,
                    traceIdBytes = traceIdBytes,
                    name = name,
                    spanKind = spanKind,
                    attributes = collector?.attributes ?: EmptyAttributeContainer,
                    links = collector?.links.orEmpty()
                )
            }

            val decision = userCode { result.decision }
            val sampled = decision == SamplingResult.Decision.RECORD_AND_SAMPLE
            val spanContext = calculateSpanContext(
                traceIdBytes = traceIdBytes,
                spanIdBytes = spanIdBytes,
                sampled = sampled,
                randomTraceId = randomTraceId,
                samplerTraceState = userCode { result.traceState },
            )

            if (decision == SamplingResult.Decision.DROP) {
                return@sdkGuardOrDefault createNonRecordingSpan(spanContext, parent = parentSpanContext)
            }

            val spanModel = SpanModel(
                clock = clock,
                processor = processor,
                name = name,
                spanKind = spanKind,
                spanType = validSpanType,
                startTimestamp = when {
                    startTimestamp > 0 -> startTimestamp
                    else -> userCode { clock.now() }
                },
                instrumentationScopeInfo = scope,
                resource = resource,
                parent = parentSpanContext,
                spanContext = spanContext,
                spanLimitConfig = spanLimitConfig,
                initialLinks = collector?.links.orEmpty(),
                initialDroppedAttributesCount = collector?.droppedAttributesCount ?: 0,
                initialDroppedLinksCount = collector?.droppedLinksCount ?: 0,
                sdkErrorHandler = sdkErrorHandler
            )
            collector?.let { spanModel.copyAttributes(it.attributes) }
            spanModel.copyAttributes(userCode { result.attributes.typedAttributesOrConvert() })
            sdkErrorHandler.guard {
                processor?.takeIf(SpanProcessor::isStartRequired)
                    ?.onStart(ReadWriteSpanImpl(spanModel), ctx)
            }
            CreatedSpan(spanModel)
        }

    /**
     * Returns [spanType] if it matches the
     * [span type syntax](https://opentelemetry.io/docs/specs/otel/trace/api/#span-type-syntax), or null
     * otherwise. An empty value means no span type. An invalid value is reported the first time only,
     * and the span is created as if no span type had been provided.
     */
    private fun validateSpanType(spanType: String?): String? {
        if (spanType.isNullOrEmpty()) {
            return null
        }
        if (SPAN_TYPE.matches(spanType)) {
            return spanType
        }
        if (invalidSpanType.tryAcquire()) {
            sdkErrorHandler.reportError(
                SdkError.ApiMisuse(
                    api = "Tracer.startSpan",
                    message = "Span type '${spanType.take(MAX_REPORTED_SPAN_TYPE_CHARS)}' from tracer " +
                        "'${scope.name}' is invalid; creating the span without a span type. " +
                        "Span types must be 1-$MAX_SPAN_TYPE_CHARS ASCII characters, start with a letter, " +
                        "and contain only ASCII letters, digits, '_', and '.'. " +
                        "Later invalid span types from this tracer are not reported.",
                    severity = SdkErrorSeverity.WARNING,
                )
            )
        }
        return null
    }

    private fun calculateSpanContext(
        traceIdBytes: ByteArray,
        spanIdBytes: ByteArray,
        sampled: Boolean,
        randomTraceId: Boolean,
        samplerTraceState: TraceState,
    ): SpanContext {
        // invalid IDs are replaced with all zeros
        return SpanContext.create(traceIdBytes, spanIdBytes) {
            isSampled = sampled
            isRandom = randomTraceId
            val entries = samplerTraceState.asMap()
            if (entries.isNotEmpty()) {
                traceState {
                    entries.forEach { (key, value) -> put(key, value) }
                }
            }
        }
    }

    private companion object {
        const val MAX_SPAN_TYPE_CHARS = 255
        const val MAX_REPORTED_SPAN_TYPE_CHARS = 64
        val SPAN_TYPE = Regex("^[A-Za-z][A-Za-z0-9_.]{0,254}$")
    }
}
