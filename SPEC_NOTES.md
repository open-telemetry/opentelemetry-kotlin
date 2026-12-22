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

## Deliberate deviations

### The default context storage is single-slot

[Context: Get current Context](https://opentelemetry.io/docs/specs/otel/context/#get-current-context)
expects the current context to be tracked per unit of execution, such as a thread or a coroutine.
By default the SDK installs a single-slot storage, which holds **one current context for the whole
process**.

There's no context storage that works on every target. Thread-local storage doesn't follow a
coroutine that resumes on another thread, and doesn't exist on JS. Single-slot storage behaves the
same everywhere and works for apps that do their telemetry work on one thread, which is common on
mobile.

### Unset OTEL_PROPAGATORS means noop

The [general SDK environment variables](https://opentelemetry.io/docs/specs/otel/configuration/sdk-environment-variables/#general-sdk-configuration)
give `OTEL_PROPAGATORS` a default of `tracecontext,baggage`. If `OTEL_PROPAGATORS` is unset, the
SDK uses a **noop** propagator instead.

The specification gives different defaults depending on how the SDK is configured. Programmatic
configuration doesn't name a default, and declarative configuration resolves an omitted propagator
to noop. The [Propagators API](https://opentelemetry.io/docs/specs/otel/context/api-propagators/#propagators-api)
says that the API must use noop propagators unless something else is configured. The SDK uses noop
everywhere, so the default doesn't depend on how it was configured. To propagate context, configure
a propagator or set `OTEL_PROPAGATORS`. See [the default is noop](docs/propagation.md#the-default-is-noop).

### Unset exporter env vars mean no exporter

The [exporter selection](https://opentelemetry.io/docs/specs/otel/configuration/sdk-environment-variables/#exporter-selection)
environment variables `OTEL_TRACES_EXPORTER`, `OTEL_LOGS_EXPORTER` and `OTEL_METRICS_EXPORTER`
default to `otlp`. If they're unset, the SDK configures **no exporter**. The `OTEL_METRIC_EXPORT_*`
variables only tune the readers that `OTEL_METRICS_EXPORTER` selects, so on their own they export
nothing. Compat builds a console reader for `OTEL_METRICS_EXPORTER=console` and applies these
settings to it. The Kotlin SDK can't build readers from environment variables yet, so it reports a
warning and ignores them.

A default OTLP exporter would send telemetry to `localhost`, which is never the right destination
on a mobile device and would waste battery and bandwidth on requests that fail. Exporting
should be something the app opts into. Set `OTEL_TRACES_EXPORTER` or `OTEL_LOGS_EXPORTER` to `otlp`
to get the OTLP exporter.

### A blank span name gives a non-recording span

The [Trace API](https://opentelemetry.io/docs/specs/otel/trace/api/#span-creation) requires a span
name, but doesn't say what to do when the name is empty. When `Tracer.startSpan()` gets an empty or
blank name, it reports a warning to the `SdkErrorHandler` and returns a **non-recording span**. That
span carries the parent's span context, so the trace isn't broken for child spans.

A span without a name can't be identified in a backend, so recording it would only add noise. A
non-recording span keeps the instrumentation working and costs nothing to export.

### No Span.recordException

The `Span` API has no `recordException` method. The
[Record Exception](https://opentelemetry.io/docs/specs/otel/trace/api/#record-exception) method is
deprecated in the specification, which recommends recording exceptions as log records instead,
so the API doesn't add it.

To record an exception on a span, wrap the operation in `Span.wrapOperation()` from `api-ext`. If
the block throws, it records an `exception` event that follows the
[exception semantic conventions](https://opentelemetry.io/docs/specs/semconv/exceptions/exceptions-spans/),
sets the status to `Error`, ends the span and then rethrows. You can also emit the exception as a
log record with `Logger.emit(exception = ...)`.

## Compat mode limitations

[Compat mode](docs/compat.md) runs the Kotlin API on top of opentelemetry-java. Where
opentelemetry-java can't express something that the Kotlin API accepts, compat mode drops it.
Each case below is a limitation of opentelemetry-java. The Kotlin `implementation` module is
not affected.

### Instrumentation scope attributes are not exported

[Get a Tracer](https://opentelemetry.io/docs/specs/otel/trace/api/#get-a-tracer) and
[Logger creation](https://opentelemetry.io/docs/specs/otel/logs/sdk/#logger-creation) require the
instrumentation scope attributes to be kept. In compat mode, the `attributes` passed to
`getTracer()`, `getLogger()` and `getMeter()` are used to tell scopes apart, but opentelemetry-java's
tracer, logger and meter builders can't take attributes, so they aren't exported.

### spanType is ignored

[SDK span creation](https://opentelemetry.io/docs/specs/otel/trace/sdk/#sdk-span-creation) uses
the span type when a span is created. This part of the specification is still in Development.
opentelemetry-java has no span type, so compat mode ignores the `spanType` passed to
`Tracer.startSpan()`.

### Logger.enabled ignores eventName

The [Logs API](https://opentelemetry.io/docs/specs/otel/logs/api/#enabled) says that `Enabled`
should accept an event name. opentelemetry-java's `Logger.isEnabled` only takes a severity and a
context, so compat mode doesn't pass `eventName` on to processors.
