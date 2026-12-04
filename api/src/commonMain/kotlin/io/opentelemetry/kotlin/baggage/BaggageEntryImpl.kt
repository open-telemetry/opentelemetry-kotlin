package io.opentelemetry.kotlin.baggage

import io.opentelemetry.kotlin.ExperimentalApi
import io.opentelemetry.kotlin.ImplementationRestricted

@OptIn(ExperimentalApi::class, ImplementationRestricted::class)
internal data class BaggageEntryImpl(
    override val value: String,
    override val metadata: BaggageEntryMetadata,
) : BaggageEntry
