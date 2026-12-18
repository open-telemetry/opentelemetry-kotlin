# Copilot code review instructions

This repo is a Kotlin Multiplatform (JVM, Android API 21+, iOS, JS) implementation of the OpenTelemetry
specification.

Review this PR as you normally would: correctness, bugs, concurrency, security and performance. In addition, check
the repo-specific points below. They don't replace your default checks.

The "Workflow" and "AI agent guidelines" sections of `AGENTS.md` are for agents writing code. Ignore them when
reviewing.

## Additional checks for this repo

- **Exceptions escaping into the host app.** The SDK is embedded in other people's apps, so telemetry must never
  destabilize the host. Flag any path where an exception could escape a public API method, a callback the SDK
  invokes, or a coroutine. Treat user-supplied code (callbacks, processors, exporters) as hostile. Invalid input
  should fall back to a safe default. Errors should go to `SdkErrorHandler`, not be swallowed silently. Failing fast
  is only acceptable when the SDK is misconfigured at initialization.
- **OpenTelemetry spec compliance.** Flag behavior that differs from the
  [OTel specification](https://opentelemetry.io/docs/specs/otel/), and link the relevant section.
- **Missing tests** for new or changed behavior.
- **Multiplatform correctness.** Code in `commonMain` must not use JVM-only APIs (`java.*`, `synchronized`,
  `@Volatile` from `kotlin.jvm`). Flag shared mutable state that isn't thread-safe on every target.
- **Public API placement and annotations:**
  - Public interfaces belong only in `api`, `api-ext`, `sdk-api` or `error-handling`. Flag public types added to
    any other module.
  - `api` stays as close to the OTel specification as possible. Enhancements and syntactic sugar that the spec
    doesn't define go in `api-ext`.
  - APIs are defined as interfaces (or enum or sealed classes), not concrete types. Interfaces must try to avoid
    default method implementations.
  - New APIs are annotated with `@ExperimentalApi`.
  - New public DSL receiver interfaces (e.g. `*ConfigDsl`, `*CreationAction`) are annotated with
    `@SubclassOptInRequired(ImplementationRestricted::class)`.
  - No global state in the public API (e.g. a global `OpenTelemetry` instance or propagator), even where the spec
    allows it.
- **Code conventions:** one class per source file. Invalid or default values are constants, not new instances.
  Default values for lambda parameters are simple. Flag constants or magic numbers repeated across the change.
  Platform code that isn't module-specific (e.g. getting the current time) belongs in `platform-implementations`.
- **Unrelated changes.** Flag drive-by refactors, formatting changes or files unrelated to the PR's stated purpose,
  and ask for them to go in a separate PR.
- **Large size.** If the diff is over 500 lines (additions + deletions), or close to it, ask the author to split it
  and say that the PR is unlikely to be reviewed otherwise. Highly mechanical changes (e.g. ABI dump files) are
  an exception.
- **PR context.** The PR must have a description and link an issue with `Fixes #123` or `Part of #123`.

## Review summary footer

End every review summary with this paragraph, unchanged:

> Fix or reply to each comment, mark it resolved, make sure CI is green, then comment that the PR is ready.
> Once these have been completed, someone will take a look at your PR.
> For further details about these steps and the review workflow, see
> [CONTRIBUTING.md](https://github.com/open-telemetry/opentelemetry-kotlin/blob/main/CONTRIBUTING.md#review).
