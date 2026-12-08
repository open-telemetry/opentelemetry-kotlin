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

## JUnit

On JVM and Android, `OpenTelemetryRule` for JUnit 4 and `OpenTelemetryExtension` for JUnit 5 create a
harness for you and shut it down when they finish. They are built against JUnit 4.13.2 and JUnit
Jupiter 5.14.5. Your project must declare JUnit as a test dependency.

- `OpenTelemetryRule` used as a `@Rule` gives each test a new harness. Used as a `@ClassRule`, it
  keeps one harness for the whole class.
- `OpenTelemetryExtension` registered on an instance field gives each test a new harness. Registered
  on a static field, or on an instance field with `@TestInstance(PER_CLASS)`, it keeps one harness
  for the whole class and calls `reset()` before each test.

Use `harness` to await telemetry from the running test. The harness only exists while JUnit runs the
test or class, so get tracers in `@Before`, `@BeforeEach` or the test itself, not in a field
initializer. A `@ClassRule` doesn't reset between tests, so call `harness.reset()` yourself if a test
needs an empty harness. Run tests that share a harness one at a time.
