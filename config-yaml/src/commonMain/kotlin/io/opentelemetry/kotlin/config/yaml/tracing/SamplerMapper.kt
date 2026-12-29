package io.opentelemetry.kotlin.config.yaml.tracing

import io.opentelemetry.kotlin.ExperimentalApi
import io.opentelemetry.kotlin.behavior.tracing.SamplerBehavior
import io.opentelemetry.kotlin.config.schema.model.ParentBasedSampler
import io.opentelemetry.kotlin.config.schema.model.Sampler
import io.opentelemetry.kotlin.error.NoopSdkErrorHandler
import io.opentelemetry.kotlin.error.SdkError
import io.opentelemetry.kotlin.error.SdkErrorHandler
import io.opentelemetry.kotlin.error.SdkErrorSeverity

/**
 * The longest chain of nested `parent_based` samplers this mapper will follow.
 *
 * A `parent_based` sampler delegates to five child samplers, and each of those can be another
 * `parent_based` sampler, so the schema allows a config file to nest them without end. Mapping a
 * file like that would recurse until the stack ran out, and nesting this deep says nothing a
 * shallower config could not, so anything deeper is treated as a configuration error.
 */
internal const val MAX_PARENT_BASED_DEPTH = 10

/**
 * Maps the `tracer_provider.sampler` section of a declarative config file onto the behavior it
 * supplies. Anything the file omits, or sets to a value the spec disallows, is left unset.
 *
 * `trace_id_ratio_based` and `probability/development` both map onto
 * [SamplerBehavior.Probability], the same sampler `OTEL_TRACES_SAMPLER=traceidratio` selects.
 * Samplers this SDK cannot build from a config file, and ratios outside 0..1, are left unset and
 * reported to [sdkErrorHandler].
 *
 * If multiple conflicting samplers are configured, this evaluates to unset (`null`). Nesting
 * `parent_based` samplers too deeply does the same: the sampler is left unset as a whole rather
 * than partly honored, so the SDK falls back to its default instead of using a sampler the file
 * never described.
 */
@OptIn(ExperimentalApi::class)
fun Sampler.toBehavior(sdkErrorHandler: SdkErrorHandler = NoopSdkErrorHandler): SamplerBehavior? {
    if (nestsDeeperThan(MAX_PARENT_BASED_DEPTH)) {
        sdkErrorHandler.reportSamplerError(
            "parent_based samplers are nested more than $MAX_PARENT_BASED_DEPTH levels deep; ignoring sampler"
        )
        return null
    }

    val configured = listOfNotNull(
        alwaysOn?.let { { SamplerBehavior.AlwaysOn } },
        alwaysOff?.let { { SamplerBehavior.AlwaysOff } },
        parentBased?.let { { it.toBehavior(sdkErrorHandler) } },
        traceIdRatioBased?.let { { ratioBehavior(TRACE_ID_RATIO_BASED, it.ratio, sdkErrorHandler) } },
        probabilityDevelopment?.let { { ratioBehavior(PROBABILITY, it.ratio, sdkErrorHandler) } },
        alwaysRecord?.let { { unsupported(ALWAYS_RECORD, sdkErrorHandler) } },
        compositeDevelopment?.let { { unsupported(COMPOSITE, sdkErrorHandler) } },
        jaegerRemoteDevelopment?.let { { unsupported(JAEGER_REMOTE, sdkErrorHandler) } },
    )

    if (configured.size > 1) {
        sdkErrorHandler.reportSamplerError("Multiple samplers are configured; ignoring sampler")
        return null
    }
    return configured.singleOrNull()?.invoke()
}

private const val TRACE_ID_RATIO_BASED = "trace_id_ratio_based"
private const val PROBABILITY = "probability/development"
private const val ALWAYS_RECORD = "always_record"
private const val COMPOSITE = "composite/development"
private const val JAEGER_REMOTE = "jaeger_remote/development"
private const val DEFAULT_RATIO = 1.0

@OptIn(ExperimentalApi::class)
private fun ratioBehavior(
    key: String,
    ratio: Double?,
    sdkErrorHandler: SdkErrorHandler,
): SamplerBehavior.Probability? {
    val value = ratio ?: DEFAULT_RATIO
    if (value in 0.0..1.0) {
        return SamplerBehavior.Probability(value)
    }
    sdkErrorHandler.reportSamplerError("$key ratio must be between 0 and 1, got $value; ignoring sampler")
    return null
}

private fun unsupported(key: String, sdkErrorHandler: SdkErrorHandler): Nothing? {
    sdkErrorHandler.reportSamplerError("$key is not supported in configuration files; ignoring sampler")
    return null
}

private fun SdkErrorHandler.reportSamplerError(message: String) {
    onError(
        SdkError.ApiMisuse(
            api = "tracer_provider.sampler",
            message = message,
            severity = SdkErrorSeverity.WARNING,
        )
    )
}

/**
 * Whether this sampler nests `parent_based` samplers more than [limit] levels deep.
 *
 * Depth is checked before anything is mapped, rather than while mapping, because a child left
 * unset means "use the spec default" — so there would be no way to tell a child the file omitted
 * from one the mapper gave up on. Checking first keeps the answer all or nothing.
 *
 * This walks no further than [limit] levels, so it stays within the stack on the files
 * [io.opentelemetry.kotlin.config.yaml.logging.toBehavior] needs it to reject.
 */
private fun Sampler.nestsDeeperThan(limit: Int): Boolean {
    val nested = parentBased ?: return false
    if (limit <= 0) {
        return true
    }
    return nested.children().any { it.nestsDeeperThan(limit - 1) }
}

/** The samplers this one delegates to, skipping the ones the file left out. */
private fun ParentBasedSampler.children(): List<Sampler> = listOfNotNull(
    root,
    remoteParentSampled,
    remoteParentNotSampled,
    localParentSampled,
    localParentNotSampled
)

private fun ParentBasedSampler.toBehavior(sdkErrorHandler: SdkErrorHandler): SamplerBehavior.ParentBased =
    SamplerBehavior.ParentBased(
        root = root?.toBehavior(sdkErrorHandler),
        remoteParentSampled = remoteParentSampled?.toBehavior(sdkErrorHandler),
        remoteParentNotSampled = remoteParentNotSampled?.toBehavior(sdkErrorHandler),
        localParentSampled = localParentSampled?.toBehavior(sdkErrorHandler),
        localParentNotSampled = localParentNotSampled?.toBehavior(sdkErrorHandler)
    )
