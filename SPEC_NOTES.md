# Spec notes

This repo aims to follow the [OpenTelemetry specification](https://opentelemetry.io/docs/specs/otel/).
Where the specification leaves a choice open (for example a `MAY` or `SHOULD` requirement), this
document records which choice the project made and why.

## Global state is discouraged

The specification allows SDKs to offer global accessors, such as a global `OpenTelemetry` instance,
global `TracerProvider` or `LoggerProvider` instances, or global propagators. opentelemetry-kotlin
deliberately doesn't provide them.

Instead, an app creates a single instance with `createOpenTelemetry` (or `createCompatOpenTelemetry`)
and passes it to the code that needs it, e.g. as a constructor parameter. Instrumentation and
libraries should take an `OpenTelemetry` parameter and read its `tracerProvider`, `loggerProvider`
and `propagator` from that, rather than looking them up from somewhere global.

This approach:

- Makes testing easier. Each test can create its own instance, e.g. one that exports to memory,
  without state leaking between tests or needing to be reset.
- Keeps dependencies explicit, so it's clear which code produces telemetry.
- Leaves the app in control of how telemetry is configured, rather than whichever code happened
  to register a global first.

If you want a singleton, you can wrap the instance you created in your own code, e.g. an `object`
in your app that holds it.

The current context is the exception. The specification requires it to be tracked implicitly, so
the SDK manages it for you. See the [context guide](docs/context.md).

New public APIs should follow this approach and not add global state.

## Metric exporters

Temporality and aggregation are chosen by the metric reader that an exporter is paired with. The
specification says they "are determined when registering Metric Exporters through their associated
MetricReader", so `MetricExporter` has no members for them. Other SDKs, such as opentelemetry-java,
ask the exporter instead. We follow the specification text because:

- Exporters you write have nothing extra to implement. The contributing guidelines strongly
  discourage default method bodies in interfaces, so a new abstract member would break every
  existing implementation.
- A composite exporter doesn't have to pick one preference when its exporters disagree.
- There is no preference callback to guard against throwing.

If a reader later needs to ask an exporter for its preference, that can be added as a separate,
optional interface without breaking existing exporters.

`GuardedMetricExporter` is internal and nothing calls it yet: the composite exporter added in a
following change calls each of its exporters through one. The guard reports anything the exporter throws as a user code error and
returns a failure, although cancelling the caller still cancels the call. It bounds `export` at 30
seconds by default, a parameter so that a reader can pass its own export timeout, and `forceFlush`
and `shutdown` at 5 seconds. A bound that elapses returns
`OperationResultCode.Timeout`, a kind of failure, and is not reported to the error handler, as for
the span and log processors. The bound cancels the coroutine, so it only stops an exporter that
suspends or checks for cancellation.

After `shutdown` has been called, `export` returns a failure without reaching the exporter, as the
specification says, and a second `shutdown` returns success without shutting the exporter down
again, and `forceFlush` returns success without calling it, both as opentelemetry-java does. The
specification doesn't say what `forceFlush` should do after `shutdown`; opentelemetry-go returns an
error there.

The guard does not serialise calls. The specification says `Export` should never be called
concurrently with itself, and opentelemetry-java and opentelemetry-go keep an export and a shutdown
from overlapping in the reader that drives the exporter, not in the exporter. Whatever drives a
`MetricExporter` here must do the same. `forceFlush` and `shutdown` are safe to call concurrently:
the exporter is shut down once.
