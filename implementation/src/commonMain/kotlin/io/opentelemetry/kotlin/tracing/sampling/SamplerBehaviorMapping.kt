package io.opentelemetry.kotlin.tracing.sampling

import io.opentelemetry.kotlin.ExperimentalApi
import io.opentelemetry.kotlin.behavior.tracing.SamplerBehavior
import io.opentelemetry.kotlin.config.dsl.tracing.mapToSampler
import io.opentelemetry.kotlin.error.SdkError
import io.opentelemetry.kotlin.error.SdkErrorHandler
import io.opentelemetry.kotlin.error.SdkErrorSeverity
import io.opentelemetry.kotlin.error.reportError
import io.opentelemetry.kotlin.init.SamplerConfigDsl

/**
 * Binds [mapToSampler] to this SDK's built-in sampler factories.
 */
internal fun SamplerConfigDsl.toSampler(behavior: SamplerBehavior): Sampler =
    behavior.mapToSampler(
        alwaysOn = { alwaysOn() },
        alwaysOff = { alwaysOff() },
        probability = { ratio -> probability(ratio) },
        parentBased = { root, remoteParentSampled, remoteParentNotSampled, localParentSampled, localParentNotSampled ->
            parentBased(
                root = root,
                remoteParentSampled = remoteParentSampled,
                remoteParentNotSampled = remoteParentNotSampled,
                localParentSampled = localParentSampled,
                localParentNotSampled = localParentNotSampled,
            )
        },
    )

@OptIn(ExperimentalApi::class)
internal fun SamplerConfigDsl.mapToBehavior(sampler: Sampler, errorHandler: SdkErrorHandler): SamplerBehavior? =
    when (sampler) {
        is AlwaysOnSampler -> SamplerBehavior.AlwaysOn
        is AlwaysOffSampler -> SamplerBehavior.AlwaysOff
        is ProbabilitySampler -> SamplerBehavior.Probability(sampler.ratio)
        is ParentBasedSampler -> SamplerBehavior.ParentBased(
            root = mapToBehavior(sampler.root, errorHandler),
            remoteParentSampled = mapToBehavior(sampler.remoteParentSampled, errorHandler),
            remoteParentNotSampled = mapToBehavior(sampler.remoteParentNotSampled, errorHandler),
            localParentSampled = mapToBehavior(sampler.localParentSampled, errorHandler),
            localParentNotSampled = mapToBehavior(sampler.localParentNotSampled, errorHandler),
        )
        else -> {
            errorHandler.reportError(
                SdkError.ApiMisuse(
                    "SamplerBehaviorMapping.mapToBehavior",
                    "Unknown sampler type: ${sampler::class.simpleName}, cannot map to SamplerBehavior",
                    SdkErrorSeverity.WARNING,
                )
            )
            null
        }
    }
