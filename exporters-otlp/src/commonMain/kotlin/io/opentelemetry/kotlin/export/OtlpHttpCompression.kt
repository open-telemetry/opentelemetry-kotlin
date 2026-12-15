package io.opentelemetry.kotlin.export

import io.opentelemetry.kotlin.ExperimentalApi

/** Request compression for OTLP HTTP exporters. */
@ExperimentalApi
public enum class OtlpHttpCompression {
    /** Send the encoded telemetry without request compression. */
    NONE,

    /** Compress requests with gzip on supported platforms (JVM and Android). */
    GZIP,
}
