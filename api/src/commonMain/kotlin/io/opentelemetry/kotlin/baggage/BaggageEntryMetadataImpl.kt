package io.opentelemetry.kotlin.baggage

import io.opentelemetry.kotlin.ExperimentalApi
import io.opentelemetry.kotlin.ImplementationRestricted

@OptIn(ExperimentalApi::class, ImplementationRestricted::class)
internal data class BaggageEntryMetadataImpl(override val value: String) : BaggageEntryMetadata
