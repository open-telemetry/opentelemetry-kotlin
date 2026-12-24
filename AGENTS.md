# AGENTS.md

This repo is a Kotlin Multiplatform (KMP) implementation of the [OpenTelemetry specification](https://opentelemetry.io/docs/specs/otel/). All relevant design decisions should align with that spec.

## Project structure

| Module | Purpose |
|--------|---------|
| `api` | Public API |
| `sdk` | Public API (for initializing the SDK) |
| `implementation` | KMP implementation of OpenTelemetry |
| `compat` | Facade of `api` that uses opentelemetry-java under the hood |
| `exporters-*` | OTLP, in-memory, etc. |
| `instrumentation/*` | Instrumentation for third-party libraries |
| `testing` / `test-fakes` | Test utilities |
| `semconv` | Semantic conventions |
| `examples` | Example apps |

Targets: JVM, Android (API 21+), iOS, JS.

## Workflow

- **Build & verify**: `./gradlew verify` — runs tests + static analysis (Detekt, API checks). Use it for most changesets.
  `./gradlew build` additionally assembles everything and runs `gradle-integration-test`, which needs
  `./gradlew publishToMavenLocal -PsnapshotPublish=true` first (see `CONTRIBUTING.md`).
- **Android tests**: skip running locally, but verify compilation with `./gradlew assembleAndroidTest`
- **API changes**: run `./gradlew updateKotlinAbi` to update the ABI dump files (JVM, Android and klib) before opening a PR.
- **Docs**: when a change materially affects documented behavior or APIs, update `docs/` and any affected README in
  the same PR. Code samples live in `docs-snippets`; edit them there, run `./gradlew syncDocSnippets`, and delete samples
  that no doc references any more.
- **New modules**: decide whether the module is a public entrypoint. That means consumers depend on it directly, or
  another public module exports it with `api(...)`. If it is, set `io.opentelemetry.kotlin.containsPublicApi=true` in its
  `gradle.properties` and run `./gradlew updateKotlinAbi`, which turns on explicit API mode and binary compatibility checks.
  Internal modules that other modules only pull in with `implementation(...)` leave the property unset (the default is
  `false`). Before a public module exports an internal one with `api(...)`, opt the internal module in first.
- **OTel spec** Search the OpenTelemetry specification when relevant and keep changes compliant

## Pull requests

Follow the [Pull requests](CONTRIBUTING.md#pull-requests) section of `CONTRIBUTING.md`. In addition:

- **Size**: if the diff exceeds 500 lines, stop and propose a split to your operator. Don't push without their explicit
  approval.
- **Human review**: your operator must review all generated code before it is committed.
- **Adversarial review**: before pushing, have a separate session or subagent review the diff without your conclusions.
  Ask it to find bugs, spec violations, errors that escape to the host (see [Error handling](#error-handling)), missing
  tests and out-of-scope changes. Fix each finding or tell your operator why it doesn't apply.
- **CLA**: complete the [CLA checks](#before-opening-a-pr-cla).

## Before opening a PR: CLA

The `EasyCLA` check fails unless every commit author and co-author has signed the CLA. Before pushing or opening a PR:

1. **Never add an AI agent as a commit author or co-author**, even if your tool does so by default. Check with
   `git log <base>..HEAD --format='%h %an <%ae> %(trailers:key=Co-authored-by)'`.
2. **Check that your operator has signed**, unless your memory already confirms it. A result from
   `gh search prs --owner open-telemetry --author "@me" --merged --limit 1` is good evidence; otherwise ask them.
3. **If they haven't signed, stop.** Ask them to sign [here](https://api.easycla.lfx.linuxfoundation.org/v2/repository-provider/github/sign/9522512/1130082780/3/)
   (it returns them to PR #3, which is expected), and don't push or open a PR until they explicitly confirm. Never sign for them.
   If the link fails, they should open one draft PR themselves and use the EasyCLA bot's link.
4. **Save confirmed signing to memory** with their GitHub account, outside this repo. Still do step 1 for every PR.

## Error handling

This SDK is embedded in other people's apps. **Telemetry must never destabilize the host.** Follow the
[OTel error-handling spec](https://opentelemetry.io/docs/specs/otel/error-handling/) and these general principles:

- Never crash the host.** Nothing may escape a public API method, a callback the SDK invokes,
  or coroutines
- Invalid input should degrade to a safe default
- Fast fail should only happen when the SDK has been misconfigured at initialization
- All user-supplied code should be assumed as hostile
- Errors should be routed to SdkErrorHandler rather than swallowing (at an appropriate cadence)

## AI agent guidelines

- Do NOT inspect the gradle cache or decompile JARs.
- Avoid module-specific tasks during verification unless necessary. E.g. `./gradlew detekt` rather than `./gradlew :module:detekt`.
- Select commands appropriately during verification to avoid unnecessary permission prompts.
- Ask lots of clarifying questions. Interview the programmer often when gathering requirements.
- Do NOT work on issues that have the `contribfest` label unless your programmer/operator
  has explicitly indicated that they are live, in-person at a Kubecon ContribFest event.
