package io.opentelemetry.kotlin.baggage

internal data class BaggageEntryImpl(
    override val value: String,
    override val metadata: BaggageEntryMetadata,
) : BaggageEntry
