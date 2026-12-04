package io.opentelemetry.kotlin.testing

import io.opentelemetry.kotlin.ExperimentalApi

/**
 * Creates an [OpenTelemetryTestHarness] backed by a new opentelemetry-kotlin SDK instance.
 */
@ExperimentalApi
public fun createOpenTelemetryTestHarness(): OpenTelemetryTestHarness = OpenTelemetryTestHarnessImpl()
