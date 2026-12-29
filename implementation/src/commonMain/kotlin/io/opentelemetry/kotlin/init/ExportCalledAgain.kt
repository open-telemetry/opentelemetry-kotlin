package io.opentelemetry.kotlin.init

/**
 * Reported when `export {}` is called more than once on a provider. Like the rest of the DSL, the last call wins.
 */
internal const val EXPORT_CALLED_AGAIN =
    "export() was called more than once. The last call is used and earlier ones are ignored."

/** Reported when the processor of the last `export {}` call cannot be created. */
internal const val EXPORT_FAILED = "Failed to create the processor from export(), continuing without it"
