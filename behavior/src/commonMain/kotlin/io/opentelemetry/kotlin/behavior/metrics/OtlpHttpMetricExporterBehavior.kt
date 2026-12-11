package io.opentelemetry.kotlin.behavior.metrics

import io.opentelemetry.kotlin.ExperimentalApi
import io.opentelemetry.kotlin.behavior.Behavior
import io.opentelemetry.kotlin.behavior.OtlpExporter
import io.opentelemetry.kotlin.behavior.OtlpHttpExporter
import io.opentelemetry.kotlin.behavior.mergeMap

/**
 * Selecting the OTLP HTTP Metric exporter.
 *
 * https://opentelemetry.io/docs/specs/otel/protocol/exporter/
 */
@OptIn(ExperimentalApi::class)
data class OtlpHttpMetricExporterBehavior(
    val delegate: OtlpHttpExporter = OtlpHttpExporter()
) : Behavior<OtlpHttpMetricExporterBehavior>, OtlpExporter by delegate {
    val signalEndpoint: String?
        get() = delegate.signalEndpoint

    constructor(
        endpoint: String? = null,
        timeout: Long? = null,
        headers: Map<String, String?>? = null,
    ) : this(OtlpHttpExporter(endpoint = endpoint, timeout = timeout, headers = headers))

    constructor(
        endpoint: String? = null,
        signalEndpoint: String? = null,
        timeout: Long? = null,
        headers: Map<String, String?>? = null,
    ) : this(OtlpHttpExporter(endpoint, signalEndpoint, timeout, headers))

    override fun mergeWith(higher: OtlpHttpMetricExporterBehavior): OtlpHttpMetricExporterBehavior {
        return copy(
            delegate = OtlpHttpExporter(
                endpoint = higher.endpoint ?: endpoint,
                signalEndpoint = higher.signalEndpoint ?: signalEndpoint,
                timeout = higher.timeout ?: timeout,
                headers = mergeMap(headers, higher.headers),
            ),
        )
    }
}
