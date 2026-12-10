package io.opentelemetry.kotlin.init

/**
 * Reported when `export {}` is called more than once on a provider. Like the rest of the DSL, the last call wins.
 */
internal const val EXPORT_CALLED_AGAIN =
    "export() was called more than once. The last call is used and earlier ones are ignored."
