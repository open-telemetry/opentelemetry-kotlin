# testing

This module provides test infrastructure for asserting the behavior of opentelemetry-kotlin.

## OpenTelemetryTestHarness

`createOpenTelemetryTestHarness()` sets up an SDK that stores exported spans and log records in
memory. It works on every target that opentelemetry-kotlin supports. `awaitSpans()` and
`awaitLogs()` suspend, so call them from a coroutine, for example `runTest` from
kotlinx-coroutines-test.

```kotlin testing-harness
suspend fun recordsSpan() {
    val harness = createOpenTelemetryTestHarness()
    try {
        harness.openTelemetry.tracerProvider.getTracer("test").startSpan("hello").end()

        val spans = harness.awaitSpans(1)
        check(spans.single().name == "hello")
    } finally {
        withContext(NonCancellable) {
            harness.openTelemetry.shutdown()
        }
    }
}
```

Telemetry is exported asynchronously, so use `awaitSpans()` and `awaitLogs()` rather than reading
`spans` and `logs` straight away. They return a snapshot once enough telemetry has been exported, or
when the timeout passes. Call `reset()` to clear collected telemetry. Before calling it, await all
the telemetry the test expects, or late exports can show up in the next test. Call
`openTelemetry.shutdown()` when you no longer need the harness.

The current context is shared across the process, so tests that rely on it should not use more than
one harness at the same time.

## JUnit 5

`OpenTelemetryExtension` is a JVM and Android JUnit 5 extension that uses opentelemetry-java under the hood.
