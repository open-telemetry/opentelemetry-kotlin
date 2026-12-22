# opentelemetry-kotlin changelog

## Unreleased

- `ReadWriteSpan.spanContext` is now read-only. Span processors can no longer replace a span's
  context or change its sampling decision. The context remains the same throughout the span's
  lifetime and after it ends. `ReadWriteLogRecord.spanContext` remains writable.
  ([#1969](https://github.com/open-telemetry/opentelemetry-kotlin/issues/1969))
- `OTEL_METRICS_EXPORTER` accepts a comma-separated list such as `otlp,console`, like
  `OTEL_TRACES_EXPORTER` and `OTEL_LOGS_EXPORTER`. Each known exporter gets its own reader, and
  unknown names are reported and skipped.
  ([#2002](https://github.com/open-telemetry/opentelemetry-kotlin/issues/2002))
- `OTEL_METRIC_EXPORT_INTERVAL` and `OTEL_METRIC_EXPORT_TIMEOUT` are read for periodic metric
  readers. The Kotlin SDK can't build readers from environment variables or a config file yet, so
  it now reports a warning instead of ignoring them silently. Readers registered with
  `meterProvider { metricReader { ... } }` are unaffected.
  ([#1985](https://github.com/open-telemetry/opentelemetry-kotlin/issues/1985))

## Version 0.12.0 (2026-12-14)

This release targets version [v1.63.0](https://github.com/open-telemetry/opentelemetry-specification/releases/tag/v1.63.0)
of the OpenTelemetry specification.

The project now has a [versioning policy](VERSIONING.md) that explains what can change before
1.0 and what stability and support guarantees apply from 1.0 onward.
([#1617](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1617))

### Migration notes

- Use `Context.root()`, `Context.current()`, and `ContextKey.create(name)` in place of
  `rootContext()`, `currentContext()`, and `createContextKey(name)`.
  ([#1747](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1747))
  ([#1774](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1774))
- Use `Baggage.create()` to build baggage. Use `Baggage.fromContext(context)`,
  `Baggage.storeInContext(context, baggage)`, and `Baggage.clearFromContext(context)` in place of
  `context.baggage`, `context.storeBaggage()`, and `context.clearBaggage()`. Use
  `Baggage.current()` to read baggage from the current context.
  ([#1769](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1769))
  ([#1797](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1797))
- Use `Span.nonRecording()` in place of `createNonRecordingSpan()`. To read a span or span
  context, use `Span.fromContext(context)` or `SpanContext.fromContext(context)`. To attach
  one to a context, use `Span.storeInContext(context, span)` or
  `SpanContext.storeInContext(context, spanContext)`. Both types also provide `current()`.
  Use `SpanContext.create()` and `SpanContext.invalid` in place of `createSpanContext()` and
  `createInvalidSpanContext()`.
  ([#1750](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1750))
  ([#1772](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1772))
  ([#1801](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1801))
- Propagator factories have moved to `TextMapPropagator.w3cTraceContext`, `TextMapPropagator.w3cBaggage`,
  `TextMapPropagator.noop`, and `TextMapPropagator.composite()`. Use `TextMapPropagator.b3(format)`
  from `propagator-b3` and `TextMapGetter.forStringMap` or `TextMapSetter.forStringMap` for string maps.
  ([#1770](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1770))
  ([#1771](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1771))
- `Tracer.startSpan()` now accepts an optional `spanType` before the creation lambda, and
  exported `SpanData` exposes it. Update custom `Tracer` and `SpanData` implementations for
  the new parameter and property. The Kotlin SDK validates the span type and exports it
  over OTLP. Compat currently ignores it.
  ([#1783](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1783))
- Tracer and logger providers use the last `export { }` block and report a warning if it is
  configured more than once. Pass all processors to `compositeSpanProcessor()` or
  `compositeLogRecordProcessor()` inside a single block to keep them all.
  ([#1832](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1832))
- Add the `io.opentelemetry.kotlin:resource-detectors` dependency if you use the host or
  device resource detectors. The existing imports still apply.
  ([#1873](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1873))
- SDK initialization now fails with `IllegalStateException` when a configured declarative
  configuration file is missing, unreadable, or invalid. The SDK reports the error to
  `SdkErrorHandler` before throwing.
  ([#1861](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1861))
- A map attribute value or log body whose keys have the same `toString()` now keeps a single entry,
  the last one, in both attributes and log bodies. Attributes used to keep every entry by renaming
  the repeated keys with a `_N` suffix (`key`, `key_1`, `key_2`).
  ([#1846](https://github.com/open-telemetry/opentelemetry-kotlin/issues/1846))
  ([#1855](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1855))
- The `testing` module's JUnit 5 `OpenTelemetryExtension` now uses `OpenTelemetryTestHarness`, and a
  JUnit 4 `OpenTelemetryRule` has been added. `spans` now returns Kotlin `SpanData`, both classes need
  the `@ExperimentalApi` opt-in, and the harness only exists while JUnit runs the test or class. Spans
  are exported asynchronously, so call `harness.awaitSpans(count)` before asserting on them. The module
  no longer depends on `compat`, `java-typealiases` or opentelemetry-java, and targets JVM 11.
  ([#1764](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1764))
- The resource attribute recording the SDK mode is renamed from `telemetry.sdk.mode` to `sdk.mode`,
  and the constant `TELEMETRY_SDK_MODE` becomes `SDK_MODE`. `telemetry.*` is reserved for semantic
  conventions, so a custom attribute there would collide with a future convention.
  ([#1822](https://github.com/open-telemetry/opentelemetry-kotlin/issues/1822))
  ([#1826](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1826))

  This is a clean break: `TELEMETRY_SDK_MODE` is removed, not deprecated. Two things to do when you
  upgrade: recompile anything that used the constant (a `const val` is inlined at the call site), and
  update any query, dashboard or exporter filter that matches the string `telemetry.sdk.mode`, since
  the emitted attribute is now `sdk.mode` and the old key no longer matches.
- `LongGauge.record`, `DoubleGauge.record`, `LongUpDownCounter.add` and `DoubleUpDownCounter.add` take an
  optional `context` parameter before `attributes`, as `Histogram.record` already does. A call that
  passes `attributes` as the second positional argument must name it or use a trailing lambda, and
  classes that implement these interfaces need to add the parameter. The change is not binary
  compatible.
  ([#1841](https://github.com/open-telemetry/opentelemetry-kotlin/issues/1841))
  ([#1856](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1856))

### 🌟 New features

- Export metrics over OTLP/HTTP with `otlpHttpMetricExporter()`. Configure temporality and
  default histogram aggregation in the exporter DSL or with
  `OTEL_EXPORTER_OTLP_METRICS_TEMPORALITY_PREFERENCE` and
  `OTEL_EXPORTER_OTLP_METRICS_DEFAULT_HISTOGRAM_AGGREGATION`.
  ([#1742](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1742))
  ([#1743](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1743))
  ([#1744](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1744))
  ([#1871](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1871))
  ([#1878](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1878))
- Implement `MetricExporter` to send metrics to a custom destination, or use the stdout,
  in-memory, and composite exporters. The SDK guards user-supplied exporters. Exporters can
  supply temporality and default aggregation per instrument kind, and composite exporters
  require their delegates to agree on both.
  ([#1753](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1753))
  ([#1758](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1758))
  ([#1766](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1766))
  ([#1823](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1823))
  ([#1831](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1831))
  ([#1838](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1838))
  ([#1839](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1839))
- The Kotlin SDK now collects measurements from observable counters and observable
  up-down counters.
  ([#1887](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1887))
- Compat can connect Kotlin metric exporters to opentelemetry-java metric readers and
  convert Java metric data for Kotlin exporters.
  ([#1835](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1835))
  ([#1877](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1877))
  ([#1881](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1881))
- Use the multiplatform `OpenTelemetryTestHarness` to collect and await spans and log
  records from a real SDK in tests, including tests that run outside JUnit.
  ([#1763](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1763))

### 📈 Enhancements

- The `Baggage`, `Scope`, `TextMapPropagator`, `TextMapGetter`, `TextMapSetter`, `SpanContext`,
  `TraceFlags`, and `TraceState` types can be used without the `@ExperimentalApi` opt-in.
  The span-context and baggage context helpers still require opt-in.
  ([#1749](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1749))
  ([#1751](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1751))
  ([#1796](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1796))
  ([#1895](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1895))
- Span processors can use `ReadWriteSpan.createdSpan` to match the span returned from
  `Tracer.startSpan()`.
  ([#1784](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1784))
- Configure W3C trace context and baggage propagators through `OTEL_PROPAGATORS` or
  declarative YAML. Both the Kotlin SDK and compat apply these settings.
  ([#1786](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1786))
  ([#1800](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1800))
  ([#1802](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1802))
- Declarative YAML supports `trace_id_ratio_based`, `probability/development`, and
  `parent_based` with configurable child samplers.
  ([#1793](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1793))
- Use `resource.detection/development` in declarative YAML to select registered resource
  detectors and filter their attributes.
  ([#1879](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1879))
- Configured tracer and logger providers can run multiple processors.
  ([#1702](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1702))
  ([#1872](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1872))
  ([#1882](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1882))
  ([#1883](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1883))
- Compat mode reads metric exporter and reader settings from environment variables, including
  `OTEL_METRICS_EXPORTER` and `OTEL_METRIC_EXPORT_MAX_BATCH_SIZE`, and builds console readers from
  them. The Kotlin SDK parses these settings but doesn't build readers from them yet.
  ([#1840](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1840))
- OTLP/HTTP exporters expose `maxConcurrentRequests` (default 5) and discard encoded
  request bodies that exceed `maxRequestBodyBytes` (default 64 MiB before compression).
  ([#1828](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1828))
  ([#1870](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1870))
- The SDK reports `OperationResultCode.Timeout` when flush or shutdown times out.
  Batch processors use a `Duration` for their flush deadline.
  ([#1663](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1663))
  ([#1777](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1777))
- The Kotlin SDK reports a warning when a span or log record drops data because it reaches
  a configured limit, at most once per span or log record.
  ([#1867](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1867))
- The SDK reuses no-op instruments by type. No-op instruments return an empty name and
  `null` for unit and description.
  ([#1732](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1732))
- LoggerProvider can now be configured with limits through the DSL.
  ([#1752](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1752))


### 🛠️ Bug fixes

- The OTLP exporters now retry HTTP 408 responses and honour their `Retry-After` header, and the wait
  between retries is randomised between half of the backoff step and the full step instead of being
  fixed. A `Retry-After` value from the server is not randomised, but it is still capped at the
  maximum attempt interval.
  ([#1847](https://github.com/open-telemetry/opentelemetry-kotlin/issues/1847))
  ([#1857](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1857))
- `ProbabilitySampler` now writes its own threshold to `th` when it samples instead of keeping a
  higher incoming one, and erases `th` when it drops the span.
  ([#1667](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1667))
- `Tracer.startSpan` with a blank name now returns a non-recording span that keeps the parent span
  context instead of an invalid span that starts a new trace. A blank name passed to
  `Span.setName` is ignored. Both cases report an `ApiMisuse` warning to the `SdkErrorHandler`.
  ([#1645](https://github.com/open-telemetry/opentelemetry-kotlin/issues/1645))
  ([#1778](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1778))
- `Scope.detach()` returns `false` when a scope attached through `Context.attach()` is
  detached out of order.
  ([#1699](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1699))
- W3C propagation drops invalid `tracestate` entries before applying entry limits, sends
  `tracestate` only with a valid `traceparent`, and accepts unknown fields containing uppercase
  characters in newer `traceparent` versions.
  ([#1739](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1739))
  ([#1824](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1824))
  ([#1868](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1868))
- Batch processors flush exporters during shutdown and default to at most 512 items per
  export batch, capped at the configured queue size.
  ([#1731](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1731))
  ([#1829](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1829))
- Attribute conversion keeps maps as maps, converts primitive arrays to typed lists, and
  preserves null elements in collections.
  ([#1707](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1707))
- Resources built from maps discard empty attribute keys. Resource attributes from YAML and
  environment variables use the same UTF-8-safe parser.
  ([#1779](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1779))
  ([#1836](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1836))
- Declarative YAML accepts a newer minor `file_format` with a warning, reports unsupported
  components and invalid limits or batch values, and reads `instrumentation/development`
  when present.
  ([#1830](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1830))
  ([#1834](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1834))
  ([#1858](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1858))
  ([#1803](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1803))

### 🧰 Tooling

- Publish Dokka API documentation to GitHub Pages.
  ([#1721](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1721))
- Document SDK and compat behaviour where it differs from the OpenTelemetry specification.
  ([#1808](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1808))
- Smoke-test the minified Android app in CI.
  ([#1785](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1785))
- Add a tvOS example app with simulator scripts.
  ([#1869](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1869))
- Move Gradle conventions to the included `build-logic` build and scope dependency and
  JavaScript toolchain repositories to their intended artifacts.
  ([#1862](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1862))
  ([#1863](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1863))
- Schedule Kotlin/JS lockfile updates and streamline the workflow for updating a PR's lockfile.
  ([#1767](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1767))
  ([#1780](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1780))
  ([#1799](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1799))
- Automate OpenTelemetry protobuf definition updates and update the definitions to v1.12.0.
  ([#1788](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1788))
  ([#1795](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1795))
- Automatically close pull requests with an unsigned contributor license agreement.
  ([#1746](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1746))

## Version 0.11.0 (2026-11-27)

This release targets version [v1.62.0](https://github.com/open-telemetry/opentelemetry-specification/releases/tag/v1.62.0)
of the OpenTelemetry specification.

### Migration notes

- `ContextFactory` and the `OpenTelemetry.context` factory have been removed. Use `rootContext()` and
  `currentContext()` from the `api` module instead.
  ([#1496](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1496))
  ([#1537](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1537))
  ([#1539](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1539))
  ([#1543](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1543))
  ([#1544](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1544))
  ([#1547](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1547))
  ([#1549](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1549))
  ([#1550](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1550))
  ([#1555](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1555))
  ([#1557](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1557))
  ([#1559](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1559))
- The current context storage is now configured by passing a `CurrentContextStorage` to `storage { }`,
  replacing `CurrentContextStorageMode`. Use `createThreadLocalCurrentContextStorage()` from
  `context-threadlocal` or `createSingleSlotCurrentContextStorage()` from `context-single-slot`. The
  `CurrentContextStorage` interface has moved from `api` to `sdk-api`.
  ([#1449](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1449))
  ([#1485](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1485))
  ([#1486](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1486))
  ([#1540](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1540))
  ([#1545](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1545))
  ([#1546](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1546))
  ([#1563](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1563))
- `Context.extractSpan()` and `Context.extractBaggage()` have been replaced by the `Context.span` and
  `Context.baggage` properties.
  ([#1694](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1694))
- `Context.asCurrentContext { }` has been removed from `api-ext`. Use `Context.runWithContext { }`
  from `api` instead, which behaves identically.
  ([#1583](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1583))
- `Span.storeInContext(context)` has been removed from `compat`. Use `context.storeSpan(span)` instead.
  ([#1583](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1583))
- `Baggage.set()` has been renamed to `put()`, and entry metadata is now passed as a `String`:
  `put(name, value, metadata = "")`.
  ([#1615](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1615))
- The B3 propagator has moved to the `propagator-b3` artifact, and `B3Format` has moved from
  `io.opentelemetry.kotlin.init` to `io.opentelemetry.kotlin.propagation`, alongside
  `createB3Propagator()`. Add the dependency and update the import.
  ([#1556](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1556))
  ([#1583](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1583))
- `propagator { }` now only accepts propagators created from the `api` module. The DSL's
  `w3cTraceContext()`, `w3cBaggage()` and `composite()` members have been removed in favour of
  `createW3CTraceContextPropagator()`, `createW3CBaggagePropagator()` and `createCompositePropagator()`.
  ([#1592](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1592))
- YAML declarative configuration has moved to the opt-in `config-declarative` artifact, so YAML is
  no longer parsed at SDK init unless you add it.
  ([#1497](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1497))
- Jaeger remote sampling has moved to the opt-in `sampler-remote` artifact. Build a sampler from a
  response you fetched with `remoteSamplerFromJson()`.
  ([#1593](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1593))
- `semconv` is no longer a transitive dependency. Add `io.opentelemetry.kotlin:semconv` if you use it.
  ([#1498](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1498))
- The `core` module has been removed. Its dependencies are now declared directly by `implementation`
  and `compat`.
  ([#1582](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1582))
- The SDK entrypoints now return `OpenTelemetrySdk` rather than `OpenTelemetry`, giving access to
  `flush()` and `shutdown()`.
  ([#1478](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1478))
- The `Clock` is now set with `clock()` in the config DSL rather than passed as a separate parameter
  when creating the SDK.
  ([#1565](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1565))
- Config DSL changes: properties that hold a single object are now write-only setters, the tracing
  and logging export DSLs have been unified, `tracerProvider { }` can only be called once (supply a
  composite for multiple processors), and `logLimits { }` has been renamed to `logRecordLimits { }`.
  ([#1563](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1563))
  ([#1564](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1564))
  ([#1569](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1569))
  ([#1633](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1633))
  ([#1697](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1697))
- The batch span and log record processors take `kotlin.time.Duration` for `scheduleDelay` and
  `exportTimeout` instead of millisecond `Long` values, and the `Ms` suffix has been dropped.
  ([#1640](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1640))
  ([#1701](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1701))
- Public APIs no longer expose okio or kotlinx.coroutines types. File paths are passed as a `String`.
  ([#1628](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1628))
- Optional lambda parameters are now nullable and timestamps are non-null across the API.
  ([#1474](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1474))
  ([#1475](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1475))
  ([#1570](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1570))
- `SeverityNumber.severityNumber` has been renamed to `value`, the `TraceFlags.hex` extension has
  moved to `io.opentelemetry.kotlin.tracing` in `api-ext`, and `StatusData.Error` now has value
  semantics.
  ([#1477](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1477))
- `AnyValue.ListValue.values` and `AnyValue.MapValue.values` have been renamed to `value`, matching the other
  `AnyValue` variants.
  ([#1583](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1583))
- `OpenTelemetrySdk.idGenerator` and `OpenTelemetrySdk.resource` have been removed. Configure the ID
  generator with `idGenerator { }`. Resource detectors still receive a `ResourceFactory` via `detect(factory)`.
  ([#1585](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1585))
- `IdGenerator.invalidTraceId` and `IdGenerator.invalidSpanId` have been removed, so custom generators no longer
  implement them. Use `createInvalidSpanContext()` for the invalid IDs.
  ([#1580](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1580))
  ([#1585](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1585))
- `SpanData.hasEnded` has been renamed to `isEnded`, matching `isRecording()`, `isValid` and `isRemote`. On
  the JVM, the getter is now `isEnded()` instead of `getHasEnded()`.
  ([#1585](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1585))
- compat's `SpanData.toOtelJavaSpan()` has been renamed to `toOtelJavaSpanData()`, since it returns
  opentelemetry-java `SpanData` rather than a `Span`.
  ([#1586](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1586))
- compat's public tracing converters have moved out of `io.opentelemetry.kotlin.tracing.ext` into the package
  of the type they convert. `toOtelJavaSpanContext()`/`toOtelKotlinSpanContext()` now live in
  `io.opentelemetry.kotlin.tracing`, and `toOtelJavaSpanData()`, `toOtelJavaEventData()` and
  `toOtelJavaLinkData()` in `io.opentelemetry.kotlin.tracing.data`. Update the imports.
  ([#1586](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1586))
- `@ExperimentalApi` is now only applied to public API symbols. `TracerProvider` and `SpanKind` are
  no longer experimental, and internal APIs are marked with the opt-in `@InternalApi` annotation.
  ([#1566](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1566))
  ([#1610](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1610))
  ([#1687](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1687))
  ([#1688](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1688))

### 📈 Enhancements

- Add `probability(ratio)` to `SamplerConfigDsl`, and support the `traceidratio` and
  `parentbased_traceidratio` values of `OTEL_TRACES_SAMPLER`.
  ([#1483](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1483))
- Add `ObservableDoubleGauge`, a `measurement` handle on asynchronous instruments, and
  `Meter.batchCallback()` for observing several instruments from one callback.
  ([#1481](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1481))
  ([#1502](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1502))
  ([#1552](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1552))
- Add `createMapTextMapGetter()` and `createMutableMapTextMapSetter()` carriers to the `api` module.
  ([#1548](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1548))
- `ReadWriteLogRecord` can remove attributes.
  ([#1716](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1716))
- Track and export the instrumentation scope's dropped attribute count.
  ([#1700](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1700))
- `flush()` and `shutdown()` run the tracer, logger and meter providers concurrently within a
  configurable timeout.
  ([#1554](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1554))
- `compat` adds `toOtelJavaSpanExporter()`, `toOtelJavaLogRecordExporter()`, `toOtelJavaSpanData()` and
  `toOtelKotlinBaggage()` conversions.
  ([#1531](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1531))
  ([#1533](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1533))
  ([#1534](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1534))
  ([#1535](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1535))
- Repeated `export { }` calls register multiple span processors.
  ([#1542](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1542))
- Environment variables are substituted in declarative config, `ConfigProvider` is populated from the
  config file's `.instrumentation` node, and the `disabled` and `log_level` fields are supported.
  ([#1454](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1454))
  ([#1484](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1484))
  ([#1621](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1621))
- Various improvements to configuration and how the DSL, YAML file, and envar configs are
  processed, including span exporter/processor envars, all `TracerProvider` DSL fields, and validation
  of batch processor values.
  ([#1462](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1462))
  ([#1499](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1499))
  ([#1500](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1500))
  ([#1504](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1504))
  ([#1505](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1505))
  ([#1510](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1510))
  ([#1594](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1594))
  ([#1595](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1595))
  ([#1620](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1620))
  ([#1622](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1622))
  ([#1623](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1623))
  ([#1624](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1624))
  ([#1635](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1635))
  ([#1636](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1636))
  ([#1684](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1684))
  ([#1717](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1717))
- Context storage reports misuse of attach/detach to `SdkErrorHandler`.
  ([#1488](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1488))
- The OTLP exporters use platform-specific Ktor engines rather than CIO.
  ([#1473](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1473))
- JVM diagnostics are logged through `java.util.logging` with the `io.opentelemetry.kotlin` logger.
  ([#1660](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1660))
- `SpanProcessor.isStartRequired()`, `isEndRequired()` and `isOnEndingRequired()` now default to `true`, so
  custom processors only override them to opt out of a callback.
  ([#1585](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1585))
- Add an `io.opentelemetry.kotlin:bom` BOM that aligns the versions of all published
  opentelemetry-kotlin artifacts. `compat-bom` now imports it, along with the
  opentelemetry-java alpha BOM.
  ([#1572](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1572))
- `compat` now exports `opentelemetry-api` and `opentelemetry-sdk` (and the `opentelemetry-bom`
  platform that versions them), so calls such as `toOtelJavaApi()` compile without adding
  opentelemetry-java as a separate dependency.
  ([#1588](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1588))

### 🛠️ Bug fixes

- Improve SDK resilience by guarding user-supplied clocks, ID generators, samplers, propagators and
  configurators, tolerating hostile throwables, keeping export workers alive after unexpected failures,
  restoring the JVM interrupt flag, and reporting errors once rather than flooding `SdkErrorHandler`.
  ([#1453](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1453))
  ([#1567](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1567))
  ([#1587](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1587))
  ([#1589](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1589))
  ([#1591](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1591))
  ([#1619](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1619))
  ([#1661](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1661))
  ([#1662](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1662))
  ([#1664](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1664))
  ([#1693](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1693))
  ([#1705](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1705))
  ([#1709](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1709))
- `forceFlush()` waits for telemetry to be exported, the default OTLP HTTP engine is closed on shutdown,
  and OTLP export requests are no longer traced by the Ktor client plugin.
  ([#1551](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1551))
  ([#1574](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1574))
  ([#1618](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1618))
- Honour `OTEL_SDK_DISABLED`.
  ([#1530](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1530))
- Accept 0 for OTLP timeouts as infinite and for schedule delay as immediate, and fall back to the signal-specific default for logs schedule delay.
  ([#1685](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1685))
- Use the process executable name in the default `service.name`, and improve the process name
  lookup on Android.
  ([#1482](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1482))
  ([#1708](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1708))
- Sampler fixes: use variable-precision rejection thresholds, compute composite sampler descriptions
  dynamically, keep the `TraceState` returned by `traceStateProvider`, treat `composableProbability()`
  ratios below 2^-56 as never sampling, and check the parent threshold against the sampled flag in
  `ComposableParentThreshold`.
  ([#1511](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1511))
  ([#1659](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1659))
  ([#1718](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1718))
  ([#1719](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1719))
  ([#1720](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1720))
- Per-event and per-link attribute count limits fall back to the global attribute limit.
  ([#1711](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1711))
- User-supplied log attributes take precedence over exception attributes when the limit is reached.
  ([#1447](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1447))
- Report the first baggage entry dropped by the 180-entry limit, and conflicting schema URLs when
  merging resources.
  ([#1698](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1698))
  ([#1704](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1704))
- Combine multiple `tracestate` header fields, and fix baggage percent encoding.
  ([#1490](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1490))
  ([#1643](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1643))
- Move new and updated trace-state entries to the front after protobuf deserialization.
  ([#1501](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1501))
- Drop baggage entry metadata on inject when it doesn't match the W3C property grammar, so it
  can no longer add list members or write CR, LF or non-ASCII characters into the header.
  ([#1578](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1578))
- Include `X-B3-Flags` in the multi-header B3 propagator's `fields()`, since inject writes it
  for debug spans.
  ([#1577](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1577))
- The noop SDK returns a real context, and the noop tracer keeps the implicit parent.
  ([#1538](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1538))
  ([#1558](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1558))
- Mark the resource and config file DSL scopes so nested receivers can't call outer members.
  ([#1541](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1541))
- In `compat`, preserve explicit empty log bodies, and default `toOtelKotlinApi()` to the platform
  error handler rather than discarding errors.
  ([#1446](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1446))
  ([#1652](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1652))
- Rename the generated protobuf package so it can't clash with opentelemetry-java.
  ([#1471](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1471))

## Version 0.10.0 (2026-11-05)

### Migration notes

- "Implicit context" has been renamed to "current context". `ImplicitContextStorage` is now
  `CurrentContextStorage` and absorbs `ScopedCurrentContextStorage`,
  `ImplicitContextStorageMode` is now `CurrentContextStorageMode` (with `GLOBAL` renamed to
  `SINGLE_SLOT`), `ContextFactory.implicit()` is now `current()`, and `asImplicitContext { }`
  is now `asCurrentContext { }`.
  ([#1294](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1294))
  ([#1336](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1336))
  ([#1428](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1428))
- `SpanFactory` and the `OpenTelemetry.span` factory have been removed. Use
  `createInvalidSpanContext()`, `createNonRecordingSpan()`, and `Context.storeSpanContext()`
instead.
  ([#1254](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1254))
  ([#1296](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1296))
- `ContextFactory.createKey()` has been removed in favour of `createContextKey()` in the `api`
  module.
  ([#1292](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1292))
- `Baggage` no longer restricts which strings can be used as keys and values. Entries that are
  not valid in the W3C header are instead skipped by the baggage propagator.
  ([#1427](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1427))

### 📈 Enhancements

- Add Linux targets.
  ([#1272](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1272))
  ([#1273](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1273))
  ([#1274](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1274))
- Add gauges and observable instruments to the metrics API: `createLongGauge`,
  `createDoubleGauge`, `createObservableLongCounter`, `createObservableDoubleCounter`,
  `createObservableLongUpDownCounter`, `createObservableDoubleUpDownCounter`, and
  `createObservableLongGauge`.
  ([#1326](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1326))
  ([#1341](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1341))
  ([#1350](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1350))
  ([#1359](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1359))
  ([#1360](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1360))
  ([#1365](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1365))
  ([#1366](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1366))
  ([#1439](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1439))
- The W3C trace context and B3 propagators can be created from the `api` module via
  `createW3CTraceContextPropagator()` and `createB3Propagator()`.
  ([#1255](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1255))
  ([#1258](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1258))
  ([#1259](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1259))
- Add `OpenTelemetry.configProvider`, which exposes the `.instrumentation` node of YAML config
  to instrumentation libraries as per the Instrumentation Configuration API.
  ([#1264](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1264))
- The OTLP HTTP exporters can be configured with custom certificates and mTLS on JVM and
  Android via `configureTls()`.
  ([#1114](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1114))
  ([#1372](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1372))
- Add an initial `Entity` interface and `ResourceFactory.createEntity()`.
  ([#1276](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1276))
  ([#1377](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1377))
- `Sampler` has a `shutdown()` function, which is called when the `TracerProvider` shuts down.
  ([#1435](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1435))
- Support the `OTEL_SDK_DISABLED` and `OTEL_LOG_LEVEL` environment variables.
  ([#1318](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1318))
  ([#1420](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1420))
- Update semantic conventions to v1.45.0.
  ([#1422](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1422))
- Various improvements to configuration and how the DSL, YAML file, and envar configs are
  processed, including span/log record processor and exporter configuration.
  ([#1233](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1233))
  ([#1235](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1235))
  ([#1236](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1236))
  ([#1246](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1246))
  ([#1252](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1252))
  ([#1257](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1257))
  ([#1265](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1265))
  ([#1266](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1266))
  ([#1268](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1268))
  ([#1269](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1269))
  ([#1270](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1270))
  ([#1275](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1275))
  ([#1277](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1277))
  ([#1281](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1281))
  ([#1290](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1290))
  ([#1295](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1295))
  ([#1317](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1317))
  ([#1346](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1346))
  ([#1347](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1347))
  ([#1358](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1358))
  ([#1361](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1361))
  ([#1362](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1362))
  ([#1363](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1363))
  ([#1364](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1364))
  ([#1436](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1436))
  ([#1437](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1437))
  ([#1443](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1443))
  ([#1444](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1444))
  ([#1463](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1463))

### 🛠️ Bug fixes

- Improve SDK resilience by routing failures in user-supplied code and the SDK itself to
  `SdkErrorHandler` rather than crashing or failing silently.
  ([#1315](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1315))
  ([#1316](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1316))
  ([#1324](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1324))
  ([#1345](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1345))
  ([#1354](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1354))
  ([#1416](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1416))
  ([#1421](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1421))
  ([#1431](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1431))
  ([#1432](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1432))
  ([#1442](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1442))
  ([#1451](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1451))
  ([#1458](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1458))
  ([#1459](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1459))
- Avoid hanging on shutdown, close OTLP HTTP clients that the SDK owns, and drop telemetry
  rather than blocking when the exporter is under pressure.
  ([#1355](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1355))
  ([#1374](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1374))
  ([#1393](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1393))
- Bound the number of concurrent OTLP export coroutines, and obtain OTLP `headers()` with a
  timeout.
  ([#1016](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1016))
  ([#1406](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1406))
- Use `OTEL_EXPORTER_OTLP_<SIGNAL>_ENDPOINT` as-is and only append `v1/<signal>` to
  `OTEL_EXPORTER_OTLP_ENDPOINT`, and percent-decode OTLP header envars.
  ([#1445](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1445))
- Read the correct environment variables for the batch log record processor, and clamp its
  batch size to the maximum queue size.
  ([#1373](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1373))
  ([#1392](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1392))
- Fix resource attribute parsing from environment variables.
  ([#1376](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1376))
- Truncate strings without splitting Unicode characters, bound recursion when copying
  `AnyValue` attributes, and compare byte array scope attributes by content.
  ([#1330](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1330))
  ([#1332](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1332))
  ([#1414](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1414))
- Treat null and empty instrument metadata equally.
  ([#1441](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1441))
- The noop tracer propagates the parent context.
  ([#1314](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1314))
- In `compat`, enforce span attribute limits, improve dropped count calculations, pass links
  to sampler predicates, and preserve multiple propagation header values.
  ([#1325](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1325))
  ([#1327](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1327))
  ([#1331](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1331))
  ([#1335](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1335))
  ([#1349](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1349))
  ([#1411](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1411))

## Version 0.9.0 (2026-10-09)

### Migration notes

- `Baggage` and `SpanContext` are now created from the `api` module with `createBaggage { }`,
  `createSpanContext(traceId, spanId) { }`, and `createInvalidSpanContext()`. The `baggage`,
  `spanContext`, `traceFlags`, and `traceState` factories have been removed from
  `OpenTelemetry`, along with the `BaggageFactory`, `SpanContextFactory`, `TraceFlagsFactory`,
  and `TraceStateFactory` interfaces.
  ([#1104](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1104))
  ([#1154](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1154))
  ([#1192](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1192))
  ([#1193](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1193))
- The built-in samplers (`alwaysOn()`, `parentBased()`, `composite { }`, etc.) are now members
  of `SamplerConfigDsl` rather than extension functions in `implementation` and `compat`.
  Remove any imports of the old extension functions.
  ([#1141](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1141))
- The default resource is now the same between `implementation` and `compat`: `service.name`
  defaults to `unknown_service:kotlin`, `telemetry.sdk.language` is `kotlin`,
  `telemetry.sdk.version` is the opentelemetry-kotlin version, and a new `telemetry.sdk.mode`
  attribute records which mode the SDK runs in.
  ([#1179](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1179))
  ([#1191](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1191))
- `SdkErrorHandler` now defaults to an implementation that logs errors to the
  platform log (e.g. Logcat) rather than discarding them.
  ([#1189](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1189))
  ([#1195](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1195))
- Environment variables that set config are now only read on JVM and Node.js targets.
  ([#1136](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1136))

### 📈 Enhancements

- Add tvOS targets.
  ([#1097](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1097))
- Some propagators can be created from the `api` module without an `OpenTelemetry` instance via
  `createW3CBaggagePropagator()`, `createCompositePropagator()`, and `createNoopPropagator()`.
  ([#1126](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1126))
  ([#1127](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1127))
  ([#1128](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1128))
- Add opt-in `hostResourceDetector()` and `deviceResourceDetector()` resource detectors,
  which populate the `os.*` and `device.*` semantic convention attributes.
  ([#1137](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1137))
  ([#1201](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1201))
- The OTLP HTTP exporters accept a `headers` provider, invoked for each request so that
  credentials can be refreshed.
  ([#1112](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1112))
  ([#1113](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1113))
- OTLP HTTP responses are handled according to OpenTelemetry specification requirement.
  ([#1149](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1149))
  ([#1156](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1156))
- Various improvements to configuration and how the DSL, YAML file, and envar configs are processed.
  ([#1060](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1060))
  ([#1061](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1061))
  ([#1065](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1065))
  ([#1066](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1066))
  ([#1069](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1069))
  ([#1078](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1078))
  ([#1087](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1087))
  ([#1090](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1090))
  ([#1093](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1093))
  ([#1094](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1094))
  ([#1099](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1099))
  ([#1103](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1103))
  ([#1105](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1105))
  ([#1110](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1110))
  ([#1115](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1115))
  ([#1118](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1118))
  ([#1119](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1119))
  ([#1132](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1132))
  ([#1165](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1165))
  ([#1167](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1167))
  ([#1200](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1200))
  ([#1203](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1203))
- Improvements to `compat` mode to better support Java -> Kotlin and Kotlin -> Java interop.
  ([#1124](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1124))
  ([#1125](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1125))
  ([#1144](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1144))
  ([#1150](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1150))
  ([#1176](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1176))
  ([#1177](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1177))
- `toOtelJavaApi()` can share opentelemetry-java's context storage by opting in with
  `context { useOtelJavaContextStorage() }`, so existing Java instrumentation sees the same
  context as Kotlin code.
  ([#1196](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1196))
- `toOtelKotlinApi()` accepts an `SdkErrorHandler`, and errors from opentelemetry-java
  exporters are reported to it rather than swallowed.
  ([#1188](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1188))
- Android defaults to a monotonic clock anchored to wall time, matching opentelemetry-android.
  ([#1085](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1085))

### 🛠️ Bug fixes

- Replace the batch processor's non-thread-safe queue with a single worker reading from a
  bounded channel.
  ([#1096](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1096))
- Reject writes from other threads while `SpanProcessor.onEnding` runs, so a span cannot be
  modified after the processor has observed it.
  ([#1064](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1064))
- Avoid holding a lock while running user-supplied lambdas for span events and links.
  ([#1143](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1143))
  ([#1182](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1182))
- Fall back to the default sampler if a custom sampler throws during construction.
  ([#1088](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1088))
  ([#1130](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1130))
- Prevent a deeply nested `parent_based` sampler in YAML config from overflowing the stack.
  ([#1071](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1071))
- Move modified `tracestate` keys to the front of the list, as per the W3C specification.
  ([#1073](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1073))
- Use the clock's time when a timestamp of zero or less is supplied, and drop invalid span
  links.
  ([#1092](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1092))
  ([#1131](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1131))
  ([#1135](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1135))
- Do not serialize all-zero trace and span IDs in OTLP payloads.
  ([#1129](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1129))
- Copy byte array attributes when they are set, and do not coerce doubles to longs.
  ([#1185](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1185))
  ([#1187](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1187))
- In `compat`, use the configured `ContextFactory` throughout so context is shared
  between Java/Kotlin implementations.
  ([#1151](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1151))
  ([#1152](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1152))
  ([#1158](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1158))
  ([#1164](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1164))
  ([#1180](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1180))
  ([#1181](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1181))
  ([#1163](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1163))

## Version 0.8.0 (2026-09-17)

### Migration notes

- `SpanProcessor.isOnEndingRequired()` no longer has a default implementation. Custom span
  processors must declare whether they need to observe a span that is ending.
  ([#895](https://github.com/open-telemetry/opentelemetry-kotlin/pull/895))
- The OTLP HTTP exporters are now configured with a lambda rather than positional
  parameters, e.g. `otlpHttpSpanExporter { endpoint = "..." }`. The request timeout, a Ktor
  engine, and a pre-configured `HttpClient` are set the same way.
  ([#994](https://github.com/open-telemetry/opentelemetry-kotlin/pull/994))
- The opentelemetry-configuration schema used by declarative config has been updated to
  v1.2.0.
  ([#1035](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1035))

### 📈 Enhancements

- [Experimental] Some configuration can now be read via YAML and environment variables in addition to the DSL (JVM only)
  ([#886](https://github.com/open-telemetry/opentelemetry-kotlin/pull/886))
  ([#831](https://github.com/open-telemetry/opentelemetry-kotlin/pull/831))
  ([#978](https://github.com/open-telemetry/opentelemetry-kotlin/pull/978))
  ([#996](https://github.com/open-telemetry/opentelemetry-kotlin/pull/996))
  ([#1009](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1009))
  ([#1010](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1010))
  ([#1013](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1013))
  ([#1015](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1015))
  ([#1017](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1017))
  ([#1023](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1023))
  ([#1029](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1029))
  ([#1030](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1030))
  ([#1036](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1036))
  ([#1042](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1042))
  ([#1043](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1043))
  ([#1045](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1045))
  ([#1048](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1048))
  ([#1049](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1049))
  ([#1050](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1050))
- `OpenTelemetrySdk` is now a `TelemetryCloseable`, so the SDK can be flushed and shut down,
  in both `implementation` and `compat`.
  ([#894](https://github.com/open-telemetry/opentelemetry-kotlin/pull/894))
  ([#999](https://github.com/open-telemetry/opentelemetry-kotlin/pull/999))
- OTLP HTTP requests are now gzip compressed.
  ([#997](https://github.com/open-telemetry/opentelemetry-kotlin/pull/997))
- OTLP exporters share a single default Ktor engine rather than creating one per exporter.
  ([#990](https://github.com/open-telemetry/opentelemetry-kotlin/pull/990))
- Processors and exporters run their coroutines on the I/O dispatcher.
  ([#898](https://github.com/open-telemetry/opentelemetry-kotlin/pull/898))
- `toOtelKotlinApi()` accepts a `Clock`, so `compat` can be given a custom clock.
  ([#1034](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1034))

### 🛠️ Bug fixes

- In `compat`, a span created without an explicit parent context now inherits the implicit
  context rather than starting a new trace.
  ([#1047](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1047))
- Run `SpanProcessor.onEnding` after releasing the span write lock, so a processor that
  hands the span to another thread cannot deadlock, and only call the processors that ask
  to observe a span starting or ending.
  ([#993](https://github.com/open-telemetry/opentelemetry-kotlin/pull/993))
  ([#895](https://github.com/open-telemetry/opentelemetry-kotlin/pull/895))
- Take a log record snapshot under a single lock, so an exported record cannot mix values
  from before and after a concurrent mutation.
  ([#892](https://github.com/open-telemetry/opentelemetry-kotlin/pull/892))
- Apply the W3C 512-character `tracestate` limit when decoding.
  ([#985](https://github.com/open-telemetry/opentelemetry-kotlin/pull/985))
- Sanitize instrument descriptions to the specification.
  ([#959](https://github.com/open-telemetry/opentelemetry-kotlin/pull/959))
- Fall back to the default, and report to `SdkErrorHandler`, when a configured value or
  limit is invalid, rather than honouring it.
  ([#1046](https://github.com/open-telemetry/opentelemetry-kotlin/pull/1046))

## Version 0.7.0 (2026-08-26)

### Migration notes

- `SdkErrorHandler` now has a single `onError(SdkError)` method in place of `onApiMisuse`,
  `onSdkCodeError`, and `onUserCodeError`.
  ([#710](https://github.com/open-telemetry/opentelemetry-kotlin/pull/710))
- `Sampler.shouldSample` now receives the trace ID as a `ByteArray` rather than a hex
  `String`.
  ([#817](https://github.com/open-telemetry/opentelemetry-kotlin/pull/817))
- The `ContextFactory.with(Context, Map)` extension has been removed. Create a key with
  `ContextFactory.createKey(name)` and use `Context.set(key, value)` instead.
  ([#837](https://github.com/open-telemetry/opentelemetry-kotlin/pull/837))
- `ReadableLogRecord` now extends the new `LogRecordData` interface and exposes
  `toLogRecordData()`, mirroring the existing `ReadableSpan`/`SpanData` split.
  ([#822](https://github.com/open-telemetry/opentelemetry-kotlin/pull/822))
- The default resource now carries a schema URL matching the semantic conventions these
  artifacts were generated from.
  ([#754](https://github.com/open-telemetry/opentelemetry-kotlin/pull/754))
- Semantic conventions have been updated to v1.44.0.
  ([#779](https://github.com/open-telemetry/opentelemetry-kotlin/pull/779))
- The opentelemetry-java BOM used by `compat` has been updated to 1.65.0.
  ([#767](https://github.com/open-telemetry/opentelemetry-kotlin/pull/767))

### 📈 Enhancements

- Add the composite sampler (`composite { }`) and the built-in composable samplers, in both
  `implementation` and `compat`.
  ([#708](https://github.com/open-telemetry/opentelemetry-kotlin/pull/708))
  ([#709](https://github.com/open-telemetry/opentelemetry-kotlin/pull/709))
  ([#772](https://github.com/open-telemetry/opentelemetry-kotlin/pull/772))
  ([#775](https://github.com/open-telemetry/opentelemetry-kotlin/pull/775))
  ([#986](https://github.com/open-telemetry/opentelemetry-kotlin/pull/986))
- Add a span event bridge, published as the new `span-event-bridge` module, which converts
  log records into span events via `spanEventBridgeLogRecordProcessor()`.
  ([#761](https://github.com/open-telemetry/opentelemetry-kotlin/pull/761))
- `IdGenerator` now declares whether it produces random trace IDs via
  `generatesRandomTraceIds`.
  ([#755](https://github.com/open-telemetry/opentelemetry-kotlin/pull/755))
- Errors raised by exporters, processors, providers, propagators, samplers, and export
  coroutines are now reported to `SdkErrorHandler`.
  ([#763](https://github.com/open-telemetry/opentelemetry-kotlin/pull/763))
  ([#771](https://github.com/open-telemetry/opentelemetry-kotlin/pull/771))
  ([#830](https://github.com/open-telemetry/opentelemetry-kotlin/pull/830))
  ([#840](https://github.com/open-telemetry/opentelemetry-kotlin/pull/840))
  ([#841](https://github.com/open-telemetry/opentelemetry-kotlin/pull/841))
  ([#842](https://github.com/open-telemetry/opentelemetry-kotlin/pull/842))
  ([#849](https://github.com/open-telemetry/opentelemetry-kotlin/pull/849))
  ([#910](https://github.com/open-telemetry/opentelemetry-kotlin/pull/910))
- OTLP exporters reuse a single Ktor `HttpClient` per engine and timeout combination rather
  than creating one per export.
  ([#843](https://github.com/open-telemetry/opentelemetry-kotlin/pull/843))

### 🛠️ Bug fixes

- Populate the event name in `compat`.
  ([#717](https://github.com/open-telemetry/opentelemetry-kotlin/pull/717))
- Link a child span to its parent correctly when the parent `Span` is decorated.
  ([#716](https://github.com/open-telemetry/opentelemetry-kotlin/pull/716))
- Fix several protobuf conversion errors in the OTLP payload, including `AnyValue`
  conversion and mapping `StatusCode` with a `when` rather than by ordinal.
  ([#757](https://github.com/open-telemetry/opentelemetry-kotlin/pull/757))
  ([#758](https://github.com/open-telemetry/opentelemetry-kotlin/pull/758))
  ([#828](https://github.com/open-telemetry/opentelemetry-kotlin/pull/828))
  ([#835](https://github.com/open-telemetry/opentelemetry-kotlin/pull/835))
  ([#903](https://github.com/open-telemetry/opentelemetry-kotlin/pull/903))
- OTLP payloads now carry one `Resource` and `InstrumentationScope` per group of spans
  rather than repeating them per span, and set `schema_url` on `ResourceSpans` and
  `ResourceLogs`.
  ([#883](https://github.com/open-telemetry/opentelemetry-kotlin/pull/883))
  ([#984](https://github.com/open-telemetry/opentelemetry-kotlin/pull/984))
- Deduplicate instrumentation scopes by name, version, schema URL, and attributes.
  ([#812](https://github.com/open-telemetry/opentelemetry-kotlin/pull/812))
  ([#988](https://github.com/open-telemetry/opentelemetry-kotlin/pull/988))
- Use spec-length zero IDs in `NoopSpanContext`, derive `SpanContextImpl.isValid` from the
  ID bytes, and construct a `SpanContext` from bytes without a hex round trip.
  ([#881](https://github.com/open-telemetry/opentelemetry-kotlin/pull/881))
  ([#896](https://github.com/open-telemetry/opentelemetry-kotlin/pull/896))
  ([#981](https://github.com/open-telemetry/opentelemetry-kotlin/pull/981))
- Accept only ASCII digits in the hex validators.
  ([#888](https://github.com/open-telemetry/opentelemetry-kotlin/pull/888))
- Do not inherit `isRemote` on locally created spans.
  ([#889](https://github.com/open-telemetry/opentelemetry-kotlin/pull/889))
- Do not throw on an out-of-range `OtelTraceState` threshold.
  ([#897](https://github.com/open-telemetry/opentelemetry-kotlin/pull/897))
- Sanitize span context trace flags rather than propagating invalid values.
  ([#819](https://github.com/open-telemetry/opentelemetry-kotlin/pull/819))
- Enforce the W3C baggage size limits when extracting baggage.
  ([#941](https://github.com/open-telemetry/opentelemetry-kotlin/pull/941))
- Do not include untrusted header values in `B3Propagator` error messages.
  ([#975](https://github.com/open-telemetry/opentelemetry-kotlin/pull/975))
- Validate instrument name syntax and sanitize instrument units to the specification.
  ([#960](https://github.com/open-telemetry/opentelemetry-kotlin/pull/960))
  ([#961](https://github.com/open-telemetry/opentelemetry-kotlin/pull/961))
- Ignore `Unset` when setting a span status, per the specification.
  ([#944](https://github.com/open-telemetry/opentelemetry-kotlin/pull/944))
- Return defensive snapshots and copies rather than live collections in `toSpanData`, the
  log record export path, and the in-memory exporters.
  ([#822](https://github.com/open-telemetry/opentelemetry-kotlin/pull/822))
  ([#899](https://github.com/open-telemetry/opentelemetry-kotlin/pull/899))
  ([#900](https://github.com/open-telemetry/opentelemetry-kotlin/pull/900))
  ([#920](https://github.com/open-telemetry/opentelemetry-kotlin/pull/920))
  ([#983](https://github.com/open-telemetry/opentelemetry-kotlin/pull/983))
- Harden `SpanModel` and `LogRecordModel` against concurrent access, and make
  `DefaultImplicitContextStorage.current` volatile.
  ([#803](https://github.com/open-telemetry/opentelemetry-kotlin/pull/803))
  ([#815](https://github.com/open-telemetry/opentelemetry-kotlin/pull/815))
  ([#816](https://github.com/open-telemetry/opentelemetry-kotlin/pull/816))
  ([#834](https://github.com/open-telemetry/opentelemetry-kotlin/pull/834))
  ([#849](https://github.com/open-telemetry/opentelemetry-kotlin/pull/849))
  ([#943](https://github.com/open-telemetry/opentelemetry-kotlin/pull/943))
  ([#949](https://github.com/open-telemetry/opentelemetry-kotlin/pull/949))
  ([#980](https://github.com/open-telemetry/opentelemetry-kotlin/pull/980))
- Stop swallowing `CancellationException` in coroutines, and rethrow from `wrapOperation`.
  ([#813](https://github.com/open-telemetry/opentelemetry-kotlin/pull/813))
  ([#950](https://github.com/open-telemetry/opentelemetry-kotlin/pull/950))
- Improve the batch processor's handling of full queues and flush requests.
  ([#827](https://github.com/open-telemetry/opentelemetry-kotlin/pull/827))
- Fix an NPE in the `compat` context adapter.
  ([#829](https://github.com/open-telemetry/opentelemetry-kotlin/pull/829))
- Sanitize nonsensical `BatchTelemetryConfig` values instead of honouring them.
  ([#902](https://github.com/open-telemetry/opentelemetry-kotlin/pull/902))
- Default the stdout exporters to `platformLog`.
  ([#942](https://github.com/open-telemetry/opentelemetry-kotlin/pull/942))
- Match span event bridge IDs by bytes rather than hex.
  ([#982](https://github.com/open-telemetry/opentelemetry-kotlin/pull/982))

## Version 0.6.0 (2026-07-28)

### Migration notes

- Pin the minimum supported Kotlin version for iOS and JS (klib) consumers at 2.4.0 in the
  version catalog, instead of implicitly tracking the Kotlin version this library is built
  with. A Kotlin update that would raise this floor now fails the min-versions integration
  test, so raising it becomes a deliberate, documented decision.
  ([#647](https://github.com/open-telemetry/opentelemetry-kotlin/pull/647))
- Clarify the minimum supported Kotlin version per target family: 2.0.0 applies to JVM
  and Android consumers only, while iOS and JS consumers need at least the Kotlin version
  this library is built with (currently 2.4.0) — a klib toolchain constraint shared by
  all KMP libraries. Both floors are now enforced by integration tests.
  ([#633](https://github.com/open-telemetry/opentelemetry-kotlin/pull/633))
- Raise the minimum supported AGP version to 8.0.2. Through no fault of
  opentelemetry-kotlin, AGP 8.0.0 bundles an R8 that fails to dex Kotlin 2.0
  `@Metadata`, so projects on that version can't build against these artifacts
  without an unusual manual R8 override. Later 8.0.x patches ship a working R8,
  making 8.0.2 — the final 8.0.x patch — a more sensible floor.
  ([#614](https://github.com/open-telemetry/opentelemetry-kotlin/pull/614))
- Raise the minimum supported Gradle version from 8.0 to 8.0.2, matching the
  AGP floor on the final 8.0.x patch.
  ([#614](https://github.com/open-telemetry/opentelemetry-kotlin/pull/614))
- Use the new name for the app id / client id
    ([#623](https://github.com/open-telemetry/opentelemetry-kotlin/pull/623))

### 🌟 New instrumentation

### 📈 Enhancements
- Implement `enabled()` on `Tracer` interface
  ([#625](https://github.com/open-telemetry/opentelemetry-kotlin/pull/625))
- Record dropped link/attribute/event counts
  ([#630](https://github.com/open-telemetry/opentelemetry-kotlin/pull/630))
  ([#631](https://github.com/open-telemetry/opentelemetry-kotlin/pull/631))
  ([#629](https://github.com/open-telemetry/opentelemetry-kotlin/pull/629))
- Implement `LoggerConfig`
  ([#704](https://github.com/open-telemetry/opentelemetry-kotlin/pull/704))
- Implementation of implicit context for coroutines
  ([#684](https://github.com/open-telemetry/opentelemetry-kotlin/pull/684))

### 🛠️ Bug fixes
- `SpanProcessor.onEnding` should be forwarded by `OtelJavaSpanProcessorAdapter`
  ([#637](https://github.com/open-telemetry/opentelemetry-kotlin/pull/637))
- `OtelJavaSpanBuilderAdapter.setStartTimestamp` should convert the startTimestamp into nanos from the specified `TimeUnit`
  ([#638](https://github.com/open-telemetry/opentelemetry-kotlin/pull/638))

### 🧰 Tooling
- Add helper action to regenerate yarn lockfile
  ([#616](https://github.com/open-telemetry/opentelemetry-kotlin/pull/616))
- Enable gradle tooling parallelism
  ([#697](https://github.com/open-telemetry/opentelemetry-kotlin/pull/697))

## Version 0.5.0 (2026-07-06)

* Attributes are now considered a stable API. 🚀

### Migration notes

- The default resource no longer includes `service.version`.
  ([#561](https://github.com/open-telemetry/opentelemetry-kotlin/pull/561))
- The default scheduled batch export delay is now 5000ms.
  ([#580](https://github.com/open-telemetry/opentelemetry-kotlin/pull/580))

### 📈 Enhancements

- Metrics now include a minimal `MeterProvider` implementation wired through the
  OpenTelemetry entry points.
  ([#527](https://github.com/open-telemetry/opentelemetry-kotlin/pull/527))
- Add initial declarative config provider interfaces.
  ([#598](https://github.com/open-telemetry/opentelemetry-kotlin/pull/598))
- Add the `AlwaysRecordSampler` implementation.
  ([#587](https://github.com/open-telemetry/opentelemetry-kotlin/pull/587))
- Add generated event semantic convention classes.
  ([#585](https://github.com/open-telemetry/opentelemetry-kotlin/pull/585))
- Attributes are now stable and no longer marked with `@ExperimentalApi`.
  ([#609](https://github.com/open-telemetry/opentelemetry-kotlin/pull/609))
- `TextMapGetter` and `TextMapSetter` carrier arguments are now nullable to align
  with the OpenTelemetry propagator API specification.
  ([#595](https://github.com/open-telemetry/opentelemetry-kotlin/pull/595))

### 🛠️ Bug fixes

- Remove println output from OTLP exporters.
  ([#560](https://github.com/open-telemetry/opentelemetry-kotlin/pull/560))
- Log a warning when an instrumentation scope name is invalid.
  ([#563](https://github.com/open-telemetry/opentelemetry-kotlin/pull/563))
- Skip OTLP HTTP export requests when there is no telemetry to export.
  ([#562](https://github.com/open-telemetry/opentelemetry-kotlin/pull/562))
- Use the trace service response model for OTLP trace responses.
  ([#573](https://github.com/open-telemetry/opentelemetry-kotlin/pull/573))
- Retry OTLP HTTP requests on retryable status codes.
  ([#574](https://github.com/open-telemetry/opentelemetry-kotlin/pull/574))
- Make `ReadWriteLogRecord.spanContext` mutable.
  ([#590](https://github.com/open-telemetry/opentelemetry-kotlin/pull/590))
- Do not export spans when `isSampled` is false.
  ([#589](https://github.com/open-telemetry/opentelemetry-kotlin/pull/589))
- Pass span links to samplers.
  ([#608](https://github.com/open-telemetry/opentelemetry-kotlin/pull/608))

### 📖 Docs

- API stability levels are now documented in a matrix in
  [api/README.md](https://github.com/open-telemetry/opentelemetry-kotlin/blob/main/api/README.md#component-stability-matrix).
  ([#579](https://github.com/open-telemetry/opentelemetry-kotlin/pull/579))
- Improve `CONTRIBUTING.md` for new contributors.
  ([#588](https://github.com/open-telemetry/opentelemetry-kotlin/pull/588))

### 🧰 Tooling

- test: add test that enforces min supported versions
  ([#521](https://github.com/open-telemetry/opentelemetry-kotlin/pull/521))
- build: attempt to fix build
  ([#524](https://github.com/open-telemetry/opentelemetry-kotlin/pull/524))
- test: add a test that cross checks propagation between impl/compat
  ([#525](https://github.com/open-telemetry/opentelemetry-kotlin/pull/525))

## Version 0.4.0 (2026-05-20)

### ⚠️ Breaking changes

- Drop platform support for x64 on iOS. This is due to the Kotlin language project
  also dropping support for iosX64. See the 
  [upstream release notes](https://kotlinlang.org/docs/whatsnew2220.html#deprecation-of-x86-64-apple-targets)
  for additional detail.
  ([#514](https://github.com/open-telemetry/opentelemetry-kotlin/pull/514))
### 📈 Enhancements

#### ✉️ Attributes

- Attributes now support equality
  ([#425](https://github.com/open-telemetry/opentelemetry-kotlin/pull/425))
- Attributes now support ByteArray value types.
  (
  [#430](https://github.com/open-telemetry/opentelemetry-kotlin/pull/430),
  [#452](https://github.com/open-telemetry/opentelemetry-kotlin/pull/452)
  )
- Attributes now support AnyValue value type.
  ([#516](https://github.com/open-telemetry/opentelemetry-kotlin/pull/516))

#### 🧳 Baggage

- The Baggage API has an initial implementation.
  ([#436](https://github.com/open-telemetry/opentelemetry-kotlin/pull/436))
- Baggage API also includes a compat layer.
  ([#433](https://github.com/open-telemetry/opentelemetry-kotlin/pull/433))
- Baggage can be created through the OpenTelemetry API.
  ([#480](https://github.com/open-telemetry/opentelemetry-kotlin/pull/480))
- Baggage can now be stored in the OpenTelemetry Context.
  ([#456](https://github.com/open-telemetry/opentelemetry-kotlin/pull/456))
- BaggageFactory now has an implementation.
  ([#457](https://github.com/open-telemetry/opentelemetry-kotlin/pull/457))

#### ✈️ Propagators

- implement compat layer for PropagatorFactory
  ([#461](https://github.com/open-telemetry/opentelemetry-kotlin/pull/461))
- add traceparent implementation
  ([#462](https://github.com/open-telemetry/opentelemetry-kotlin/pull/462))
- create compat adapter for propagators
  ([#460](https://github.com/open-telemetry/opentelemetry-kotlin/pull/460))
- Implement W3C TraceContext Propagator
  ([#467](https://github.com/open-telemetry/opentelemetry-kotlin/pull/467))
- create entrypoint for propagators
  ([#469](https://github.com/open-telemetry/opentelemetry-kotlin/pull/469))
- Initial implementation of the TextMapPropagator API.
  ([#455](https://github.com/open-telemetry/opentelemetry-kotlin/pull/455))
- New spec-compliant support for W3CBaggagePropagator has been added.
  ([#458](https://github.com/open-telemetry/opentelemetry-kotlin/pull/458))
- TextMapGetter now has getAll() method, per specification.
  ([#466](https://github.com/open-telemetry/opentelemetry-kotlin/pull/466))

#### Miscellaneous Enhancements

- feat(sampling): implement probability sampler
  ([#398](https://github.com/open-telemetry/opentelemetry-kotlin/pull/398))
- Initial API scaffolding has been created for Meter.
  ([#414](https://github.com/open-telemetry/opentelemetry-kotlin/pull/414))
- Initial API scaffolding for MeterProvider api.
  ([#437](https://github.com/open-telemetry/opentelemetry-kotlin/pull/437))
- OTLP exporters now allow users to provide a custom HttpClient.
  ([#431](https://github.com/open-telemetry/opentelemetry-kotlin/pull/431))
- support AnyValue in Logger.emit()
  ([#490](https://github.com/open-telemetry/opentelemetry-kotlin/pull/490))
- Scaffold MeterProvider config and compat layer
  ([#498](https://github.com/open-telemetry/opentelemetry-kotlin/pull/498))
- allow supplying a custom implicit context storage mechanism
  ([#470](https://github.com/open-telemetry/opentelemetry-kotlin/pull/470))
- thread local context storage
  ([#479](https://github.com/open-telemetry/opentelemetry-kotlin/pull/479))
- TraceState now has an initial implementation.
  ([#464](https://github.com/open-telemetry/opentelemetry-kotlin/pull/464))
- Provide implementation of AnyValue
  ([#453](https://github.com/open-telemetry/opentelemetry-kotlin/pull/453))
- LogLimit can now be configured from environment variables.
  ([#407](https://github.com/open-telemetry/opentelemetry-kotlin/pull/407))

### 🛠️ Bug fixes

- fix: specify span kind correctly in protobuf
  ([#417](https://github.com/open-telemetry/opentelemetry-kotlin/pull/417))
- fix: prevent empty key for attributes
  ([#424](https://github.com/open-telemetry/opentelemetry-kotlin/pull/424))
- fix: hook up attributes in compat resource implementation
  ([#423](https://github.com/open-telemetry/opentelemetry-kotlin/pull/423))
- fix: ensure that resource attributes don't have limits
  ([#429](https://github.com/open-telemetry/opentelemetry-kotlin/pull/429))
- fix: handle unexpected values in attributes
  ([#432](https://github.com/open-telemetry/opentelemetry-kotlin/pull/432))
- Enforce attribute size limit for byte array attribute values.
  ([#468](https://github.com/open-telemetry/opentelemetry-kotlin/pull/468))
- Invalid configs should not throw exceptions.
  ([#504](https://github.com/open-telemetry/opentelemetry-kotlin/pull/504))
- Don't throw when using the DSL to configure exporters and processors.
  ([#503](https://github.com/open-telemetry/opentelemetry-kotlin/pull/503))
- Remove throws on init in trace and span context usage scenarios
  ([#506](https://github.com/open-telemetry/opentelemetry-kotlin/pull/506))

### 📖 Docs
 
- docs: Add SIG meeting info and welcoming language
  ([#493](https://github.com/open-telemetry/opentelemetry-kotlin/pull/493))
- docs: add link for getting started instructions
  ([#484](https://github.com/open-telemetry/opentelemetry-kotlin/pull/484))

### 🧰 Tooling

- Add fuzz tests for trace context
  ([#492](https://github.com/open-telemetry/opentelemetry-kotlin/pull/492))

## Version 0.3.0 (2026-04-21)

- Alter Tracing API so that `Span` does not include readable values
  ([#267](https://github.com/open-telemetry/opentelemetry-kotlin/pull/267))
- Move packages of several APIs
  ([#321](https://github.com/open-telemetry/opentelemetry-kotlin/pull/321))
  ([#295](https://github.com/open-telemetry/opentelemetry-kotlin/pull/295))
  ([#293](https://github.com/open-telemetry/opentelemetry-kotlin/pull/293))
- Alter resource API
  ([#288](https://github.com/open-telemetry/opentelemetry-kotlin/pull/288))
- Add SDK instance level support of ShutdownState
  ([#300](https://github.com/open-telemetry/opentelemetry-kotlin/pull/300))
- Provide return value for Scope#detach()
  ([#287](https://github.com/open-telemetry/opentelemetry-kotlin/pull/287))
- Disallow creating span events during creation
  ([#290](https://github.com/open-telemetry/opentelemetry-kotlin/pull/290))
- Add isRemote flag to SpanContext
  ([#289](https://github.com/open-telemetry/opentelemetry-kotlin/pull/289))
- Add DSL for configuring samplers
  ([#297](https://github.com/open-telemetry/opentelemetry-kotlin/pull/297))
  ([#314](https://github.com/open-telemetry/opentelemetry-kotlin/pull/314))
  ([#325](https://github.com/open-telemetry/opentelemetry-kotlin/pull/325))
  ([#346](https://github.com/open-telemetry/opentelemetry-kotlin/pull/346))
- Capture default attributes in resource object
  ([#308](https://github.com/open-telemetry/opentelemetry-kotlin/pull/308))
  ([#317](https://github.com/open-telemetry/opentelemetry-kotlin/pull/317))
- Add ResourceFactory API
  ([#299](https://github.com/open-telemetry/opentelemetry-kotlin/pull/299))
- Bump JavaScript dependencies
  ([#309](https://github.com/open-telemetry/opentelemetry-kotlin/pull/309))
- Support exception parameter in Logger interface
  ([#296](https://github.com/open-telemetry/opentelemetry-kotlin/pull/296))
- Move createKey() function to ContextFactory
  ([#291](https://github.com/open-telemetry/opentelemetry-kotlin/pull/291))
- Implement the AlwaysOn/AlwaysOff built-in samplers
  ([#306](https://github.com/open-telemetry/opentelemetry-kotlin/pull/306))
- Move additional interfaces to sdk-api
  ([#311](https://github.com/open-telemetry/opentelemetry-kotlin/pull/311))
- Add API for span conversion
  ([#316](https://github.com/open-telemetry/opentelemetry-kotlin/pull/316))
- Support logging structured messages
  ([#313](https://github.com/open-telemetry/opentelemetry-kotlin/pull/313))
- Configure attribute limits on traces/logs
  ([#324](https://github.com/open-telemetry/opentelemetry-kotlin/pull/324))
- Allow resources to be specified at a global level
  ([#323](https://github.com/open-telemetry/opentelemetry-kotlin/pull/323))
- Alter DSL for configuring built-in samplers
  ([#327](https://github.com/open-telemetry/opentelemetry-kotlin/pull/327))
- Ensure span id is generated before sampling decisions
  ([#335](https://github.com/open-telemetry/opentelemetry-kotlin/pull/335))
- Add global attribute limits
  ([#328](https://github.com/open-telemetry/opentelemetry-kotlin/pull/328))
- Add attributes from sampling result to span
  ([#338](https://github.com/open-telemetry/opentelemetry-kotlin/pull/338))
- Remove recordException() from API
  ([#320](https://github.com/open-telemetry/opentelemetry-kotlin/pull/320))
- Ensure that TraceState complies with W3C TraceContext spec
  ([#345](https://github.com/open-telemetry/opentelemetry-kotlin/pull/345))
- Disallow overriding span status once set to Ok
  ([#357](https://github.com/open-telemetry/opentelemetry-kotlin/pull/357))
- Add bounding for OTLP response body
  ([#361](https://github.com/open-telemetry/opentelemetry-kotlin/pull/361))
- Create parent based sampler
  ([#349](https://github.com/open-telemetry/opentelemetry-kotlin/pull/349))
- Update semantic conventions to v1.40.0
  ([#363](https://github.com/open-telemetry/opentelemetry-kotlin/pull/363))
- Bump JavaScript dependency versions
  ([#360](https://github.com/open-telemetry/opentelemetry-kotlin/pull/360))
- Add ability to override span context
  ([#358](https://github.com/open-telemetry/opentelemetry-kotlin/pull/358))
- Add makeCurrent() API to ContextFactory
  ([#351](https://github.com/open-telemetry/opentelemetry-kotlin/pull/351))
- Allow specifying timeout for OTLP export
  ([#386](https://github.com/open-telemetry/opentelemetry-kotlin/pull/386))

## Version 0.2.0 (2026-03-11)

- Set explicit minCompileSdk at 34
  ([#214](https://github.com/open-telemetry/opentelemetry-kotlin/pull/214))
- Set minimum supported AGP version of 7.1.3 explicitly
  ([#219](https://github.com/open-telemetry/opentelemetry-kotlin/pull/219))
- Move various interfaces to `sdk-api` module to denote they should not be used when writing instrumentation
  ([#223](https://github.com/open-telemetry/opentelemetry-kotlin/pull/223))
  ([#224](https://github.com/open-telemetry/opentelemetry-kotlin/pull/224))
  ([#240](https://github.com/open-telemetry/opentelemetry-kotlin/pull/240))
- Various API changes to better align with the OpenTelemetry specification
  ([#225](https://github.com/open-telemetry/opentelemetry-kotlin/pull/225))
  ([#222](https://github.com/open-telemetry/opentelemetry-kotlin/pull/222))
  ([#228](https://github.com/open-telemetry/opentelemetry-kotlin/pull/228))
  ([#233](https://github.com/open-telemetry/opentelemetry-kotlin/pull/233))
  ([#235](https://github.com/open-telemetry/opentelemetry-kotlin/pull/235))
  ([#242](https://github.com/open-telemetry/opentelemetry-kotlin/pull/242))
  ([#239](https://github.com/open-telemetry/opentelemetry-kotlin/pull/239))
  ([#241](https://github.com/open-telemetry/opentelemetry-kotlin/pull/241))
  ([#238](https://github.com/open-telemetry/opentelemetry-kotlin/pull/238))
  ([#248](https://github.com/open-telemetry/opentelemetry-kotlin/pull/248))
  ([#245](https://github.com/open-telemetry/opentelemetry-kotlin/pull/245))
  ([#247](https://github.com/open-telemetry/opentelemetry-kotlin/pull/247))
  ([#246](https://github.com/open-telemetry/opentelemetry-kotlin/pull/246))
- Include semantic conventions by default as dependency of core module
  ([#249](https://github.com/open-telemetry/opentelemetry-kotlin/pull/249))
- Update opentelemetry-java to 1.60.1
  ([#260](https://github.com/open-telemetry/opentelemetry-kotlin/pull/260))

## Version 0.1.0 (2026-02-20)

- Initial donation of code to opentelemetry-kotlin. The project now uses io.opentelemetry
  coordinates
  ([#3](https://github.com/open-telemetry/opentelemetry-kotlin/pull/3))
- Removed 'opentelemetry-kotlin' prefix from all modules
  ([#17](https://github.com/open-telemetry/opentelemetry-kotlin/pull/17))
- A User-Agent header is now added to OTLP exporters
  ([#53](https://github.com/open-telemetry/opentelemetry-kotlin/pull/53))
- `SpanProcessor` now exposes `onEnding()`
  ([#50](https://github.com/open-telemetry/opentelemetry-kotlin/pull/50))
- Added stdout exporters
  ([#58](https://github.com/open-telemetry/opentelemetry-kotlin/pull/58))
- Exporters and processors now use `suspend`
  ([#64](https://github.com/open-telemetry/opentelemetry-kotlin/pull/64))
  ([#68](https://github.com/open-telemetry/opentelemetry-kotlin/pull/68))
- Added in-memory exporters for testing
  ([#54](https://github.com/open-telemetry/opentelemetry-kotlin/pull/54))
- LoggerProvider and TracerProvider now implement `shutdown()` and `forceFlush()`
  ([#86](https://github.com/open-telemetry/opentelemetry-kotlin/pull/86))
- The project now builds using AGP 9
  ([#87](https://github.com/open-telemetry/opentelemetry-kotlin/pull/87))
- Provided syntactic sugar for wrapping an operation in an implicit `Context`
  ([#89](https://github.com/open-telemetry/opentelemetry-kotlin/pull/89))
- Expose `enabled()` API on `Logger`
  ([#91](https://github.com/open-telemetry/opentelemetry-kotlin/pull/91))
- Provided syntactic sugar for tracing an operation with a `Span`
  ([#55](https://github.com/open-telemetry/opentelemetry-kotlin/pull/55))
- The `api` module has been split into `api` and `sdk-api`. `api` is intended for instrumentation
  authors; `sdk-api` is intended for application developers who instantiate OpenTelemetry. Several APIs
  have been moved to the `sdk-api` module in this release.
  ([#120](https://github.com/open-telemetry/opentelemetry-kotlin/pull/120))
- `createNoopTelemetry()` is deprecated in favor of `NoopOpenTelemetry`
  ([#130](https://github.com/open-telemetry/opentelemetry-kotlin/pull/130))

## Legacy release notes made under io.embrace coordinates

# 0.7.0

*Oct 15, 2025*

- Initial OTLP export implementation
- Various API changes and improvements

# 0.6.0

*Sep 25, 2025*

- Performance improvements and optimizations

# 0.5.1

*Sep 15, 2025*

- Fixes dependency resolution error in `opentelemetry-kotlin-implementation` module that was
  introduced in 0.5.0

# 0.5.0

*Sep 15, 2025*

- Various API changes and improvements

# 0.4.2

*Sep 4, 2025*

- Various API changes and improvements

# 0.4.1

*Aug 30, 2025*

- Various API changes and improvements

# 0.4.0

*Aug 18, 2025*

- Initial implementation of Logging + Tracing APIs

# 0.3.1

*Aug 09, 2025*

- Various API changes and fixes to the adapter implementations

# 0.3.0

*Aug 15, 2025*

- Various alterations across API surface

# 0.2.5

*July 29, 2025*

- Improve API and implementation of `Context`

# 0.2.4

*July 29, 2025*

- Miscellaneous alterations to public API surface

# 0.2.3

*July 21, 2025*

- Added more experimental interfaces to the API surface

# 0.2.2

*July 17, 2025*

- Added more experimental interfaces to the API surface

# 0.2.1

*July 10, 2025*

- Added more experimental interfaces to the API surface

# 0.2.0

*July 4, 2025*

- Added more experimental interfaces to the API surface

# 0.1.4

*June 30, 2025*

- Added more experimental interfaces to the API surface

# 0.1.3

*June 23, 2025*

- Fixes how context is set on spans

# 0.1.2

*June 20, 2025*

- Bump dependency versions used to build project
- Miscellaneous tweaks to API surface

# 0.1.1

*May 2, 2025*

- Specified explicit Kotlin toolchain of 1.8
- Miscellaneous tweaks to API surface in response to external feedback

## 0.1.0

*April 14, 2025*

- Initial release
