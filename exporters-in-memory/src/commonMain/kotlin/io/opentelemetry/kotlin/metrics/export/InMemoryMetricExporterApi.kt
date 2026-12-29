package io.opentelemetry.kotlin.metrics.export

import io.opentelemetry.kotlin.ExperimentalApi
import io.opentelemetry.kotlin.error.guardOrDefault
import io.opentelemetry.kotlin.init.ExportConfigDsl
import io.opentelemetry.kotlin.metrics.data.AggregationTemporality
import io.opentelemetry.kotlin.metrics.instrument.InstrumentKind

/**
 * Creates an in-memory metric exporter that stores telemetry in memory.
 * This is intended for development/testing rather than production use.
 */
@ExperimentalApi
public fun ExportConfigDsl.inMemoryMetricExporter(
    aggregationTemporality: (InstrumentKind) -> AggregationTemporality = { AggregationTemporality.CUMULATIVE },
    defaultAggregation: (InstrumentKind) -> DefaultAggregation = { DefaultAggregation.DEFAULT },
): InMemoryMetricExporter = InMemoryMetricExporterImpl(
    aggregationTemporality = { kind ->
        sdkErrorHandler.guardOrDefault(
            AggregationTemporality.CUMULATIVE,
            "Failed to resolve aggregation temporality",
        ) {
            aggregationTemporality(kind)
        }
    },
    defaultAggregation = { kind ->
        sdkErrorHandler.guardOrDefault(
            DefaultAggregation.DEFAULT,
            "Failed to resolve default aggregation",
        ) {
            defaultAggregation(kind)
        }
    },
)
