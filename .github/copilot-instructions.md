# Copilot code review instructions

This repo is a Kotlin Multiplatform implementation of the OpenTelemetry specification. Read
`AGENTS.md` and
`CONTRIBUTING.md` for the full rules. When reviewing a pull request, focus on the points below.

## Review focus, in priority order

1. **Exceptions escaping into the host app.** The SDK is embedded in other people's apps. Flag any
   path where an
   exception could escape a public API method, a callback the SDK invokes, or a coroutine. Invalid
   input should fall
   back to a safe default, and errors should go to `SdkErrorHandler`, not be swallowed silently. See
   `AGENTS.md#error-handling`.
2. **OpenTelemetry spec compliance.** Flag behavior that differs from the
   [OTel specification](https://opentelemetry.io/docs/specs/otel/), and link the relevant section.
3. **Missing tests** for new or changed behavior.
4. **Large size** if the PR diff is over 500 lines (additions + deletions) or near to this limit,
   ask the author to split it and state that the PR is unlikely to be reviewed. Exceptions to this
   rule can be made for highly mechanical refactors (e.g. ABI dumps).
5. **PR context** the PR must have a description and be linked with an issue with either `Fixes #123` or `Part of #123`.

## Review summary footer

End every review summary with this paragraph, unchanged:

> Fix or reply to each comment, mark it resolved, make sure CI is green, then comment that the PR is
> ready.
> Once these have been completed, someone will take a look at your PR.
> For further details about these steps and the review workflow, see
> [CONTRIBUTING.md](https://github.com/open-telemetry/opentelemetry-kotlin/blob/main/CONTRIBUTING.md#review).
