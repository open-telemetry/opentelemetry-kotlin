# OpenTelemetry Kotlin Versioning

This document explains how opentelemetry-kotlin meets the
[OpenTelemetry versioning and stability spec](https://opentelemetry.io/docs/specs/otel/versioning-and-stability/).

## Version numbers

This project follows [Semantic Versioning 2.0.0](https://semver.org/). Versions have the form
`MAJOR.MINOR.PATCH`.

- All artifacts are released together and share the same version.
- Use the `bom` to keep artifact versions aligned. If you use `compat`, use `compat-bom` instead.
- Most releases bump `MINOR`. `PATCH` releases are only for urgent fixes.

## Before 1.0

The project is not yet stable. While the version is `0.x`:

- Any `MINOR` release may contain breaking changes.
- Breaking changes are listed in [CHANGELOG.md](CHANGELOG.md).

The rules below apply from `1.0.0` onwards.

## Stability guarantees

A stable API will not have breaking changes unless the `MAJOR` version is bumped.

A breaking change is any change that:

- stops Kotlin code that uses the API from compiling (source compatibility)
- stops already compiled JVM or Android code from running without a rebuild (binary compatibility)
- changes behavior in a way that forces callers to change their code

The SDK configuration DSL is covered by these guarantees.

These are not covered:

- Binary compatibility of klibs (iOS, tvOS, JS). Source compatibility still applies.
- Calling the API from Java.
- Code marked with an opt-in annotation (see below).
- Code in a package that contains `internal`, even if it is public.
- Modules that are not published as a public API.

The same guarantees apply to the public API of the contrib modules (see
[Contrib modules](#contrib-modules)).

API changes are checked on every PR with ABI dump files (see [CONTRIBUTING.md](CONTRIBUTING.md)).

## Unstable code

Unstable code is marked with an opt-in annotation:

- `@ExperimentalApi` marks APIs that are not yet stable.
- `@IncubatingApi` marks semantic conventions that are still incubating.

Code with these annotations may change or be removed in any release. When an API becomes stable,
its annotation is removed in a `MINOR` release.

## Deprecation

Stable APIs are deprecated before they are removed. A deprecated API stays until the next `MAJOR`
release.

## Support for old major versions

When a new `MAJOR` version of the API is released, the previous `MAJOR` version is supported for at
least 3 years. This means:

- no breaking changes
- an SDK that supports its latest `MINOR` version is maintained
- bug and security fixes are backported
- new features are usually not backported

When a new `MAJOR` version of the SDK is released, the previous `MAJOR` version is supported for at
least 1 year.

## Contrib modules

The contrib modules are the instrumentation modules published from the `instrumentation/`
directory: `instrumentation-ktor-client` and `instrumentation-ktor-server` today, plus any module
added there in a future release. They are released with the same version as the rest of the project.

- A contrib module is updated and released in a timely fashion when a release of the API, the SDK or
  the semantic conventions contains a change that affects it, so that users can update to the latest
  version without being held back by the modules they depend on.
- The public parts of a contrib module (constructors, configuration and interfaces) stay backward
  compatible. The rules in [Stability guarantees](#stability-guarantees) apply to them.
- When a new `MAJOR` version of a contrib module is released, the previous `MAJOR` version is
  supported for at least one year. This means no breaking changes, and bug and security fixes are
  backported for that period.
- A contrib module that is available with a supported API `MAJOR` version is maintained for the
  support period of that API version, including bug and security fixes. See
  [Support for old major versions](#support-for-old-major-versions). Feature development on it is
  not recommended.

A contrib module may break stability when a required third party library, such as a server or a
client SDK, breaks stability. Older versions should stay stable where that is practical, and a new,
incompatible version of an integration is published as a separate contrib module rather than as a
breaking change to the existing one.

The telemetry a contrib module emits follows the rules in
[Telemetry stability](#telemetry-stability).

## Platform support

The minimum supported versions are:

| Tool                    | Minimum version |
|-------------------------|-----------------|
| Kotlin language/API     | 2.0             |
| Kotlin Gradle plugin    | 2.0.0 (JVM and Android), 2.4.0 (iOS, tvOS, JS) |
| Gradle                  | 8.0.2           |
| JVM                     | 11              |
| Android                 | API 21          |

The `gradle-integration-test` module checks these minimums on every PR.

Minimum versions may be raised in a `MINOR` release. This includes raising the minimum Kotlin
version to a newer `MINOR` Kotlin release (for example, from 2.0 to 2.3), along with Gradle, the JVM
or the Android API level when required. Any change is noted in [CHANGELOG.md](CHANGELOG.md).

## Telemetry stability

Instrumentation modules (for example, `instrumentation-ktor-client`) emit telemetry that follows the
[OpenTelemetry semantic conventions](https://opentelemetry.io/docs/specs/semconv/). Changes to
emitted telemetry follow the
[telemetry stability spec](https://opentelemetry.io/docs/specs/otel/telemetry-stability/):

- Adding new spans, metrics, events, log records or attributes is not a breaking change.
- All instrumentation modules are currently unstable. The telemetry they emit may change in any
  release.
- Once an instrumentation module is marked stable, breaking changes to its telemetry (such as
  renaming or removing a span, metric or attribute) require a `MAJOR` release.

## The `compat` module

`compat` is built on top of [opentelemetry-java](https://github.com/open-telemetry/opentelemetry-java).
A `MINOR` release may raise the opentelemetry-java version it depends on. Use `compat-bom` to keep
these versions aligned.
