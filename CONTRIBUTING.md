# Contributing to opentelemetry-kotlin

Please open an issue on GitHub with your bug report/feature request and somebody will get back to
you on whether it's something that is actively being worked on, or whether external contributions
would be accepted.

## Setting up development environment

1. Fork and clone the repository
2. Install the following prerequisites:
   1. JDK >=11 (OpenJDK 21 via https://sdkman.io/ is recommended)
   2. **Android SDK** — Android Studio bundles the SDK and is the easiest route: https://developer.android.com/studio.
      If installing the SDK manually, ensure the following packages are present:
      - `platforms;android-36`
      - `build-tools;36.0.0`
      - `platform-tools`
   3. **Xcode** (macOS only) — the full Xcode app is required, not just the command-line tools.
      Install from the Mac App Store, then run:
      ```bash
      sudo xcode-select -s /Applications/Xcode.app/Contents/Developer
      sudo xcodebuild -license accept
      ```
      The supported Xcode version depends on the Kotlin version used in the project — check the
      [Kotlin Multiplatform compatibility guide](https://kotlinlang.org/docs/multiplatform/multiplatform-compatibility-guide.html).
      If your Xcode version is newer than the supported range, iOS simulator tests will fail; either
      install a supported iOS platform runtime via **Xcode → Settings → Platforms**, or exclude the
      tests temporarily with `-x iosSimulatorArm64Test -x iosArm64Test`.
      tvOS simulator tests are skipped by default (including on CI, as tvOS shares the iOS
      implementation). To run them, install a tvOS platform runtime and pass
      `-Pio.opentelemetry.kotlin.enableTvosTests=true`.
   4. Android Studio or IntelliJ IDEA are recommended
3. Follow [Running the full build including the integration test](#running-the-full-build-including-the-integration-test)
   to confirm the project builds
4. Open an issue or update these docs if there was a step missing from these instructions!

### Verifying a changeset

`./gradlew verify` runs static analysis and tests for every module except `gradle-integration-test`.
This should be sufficient for most changesets.

`./gradlew ciBuild -x :gradle-integration-test:test` reproduces the `gradle-test` CI job. It is
slower than `verify` because it also assembles every module, the benchmarks and the example app.

Code coverage (Kover) is only enabled on CI, because it instruments every JVM test. To generate a
coverage report locally, run:

```bash
./gradlew koverXmlReport -Pio.opentelemetry.kotlin.coverage=true   # writes build/reports/kover/report.xml
```

### Code samples in docs

Code samples in `docs/` and the module READMEs are copied from the `docs-snippets` module, which is
compiled as part of `verify`. This means that an API change that breaks a doc sample fails the build.

To add or change a sample:

1. Create one file per sample in `docs-snippets/src/<sourceSet>/kotlin/...`. Use `commonMain` unless
   the sample is platform-specific. Put the lines to show between `// region <snippet-id>` and
   `// end-region`, both at the start of a line. Keep the package and imports outside the region.
   Samples that aren't Kotlin source (Gradle `.kts`, Swift) go in `docs-snippets/src/gradle/` or
   `docs-snippets/src/swift/`. They're synced but not compiled.
2. In the markdown, add the id after the language on the opening line of a code fence, e.g.
   ```` ```kotlin <snippet-id> ````. GitHub only uses the first word to highlight the code.
3. Run `./gradlew syncDocSnippets` to copy the sample into the fence.

The lines between the tags are copied as they are, so write the sample at the top level of the file
rather than indented inside a function. The only substitution is `{{otelKotlinVersion}}`, which
becomes `io.opentelemetry.kotlin.latestReleaseVersion` from `gradle.properties`. The "Prepare release
branch" workflow sets that property to the version being released.

`./gradlew checkDocSnippets` (part of `verify`) fails if any markdown is out of date, if a fence
names an unknown snippet, if a file doesn't contain exactly one snippet, or if two files use the same
snippet id. Edit the sample, not the markdown: the next sync overwrites edits made inside a synced
fence.

The snippet task's own tests live in the `build-logic` included build and run with `./gradlew :build-logic:test`.

### Running the full build including the integration test

The `gradle-integration-test` module verifies that the library's published artifacts are consumable
by the minimum supported Gradle version. It requires the snapshot artifacts to be published to
Maven Local first. This is a separate step because running both in the same Gradle invocation causes
a race condition with Kotlin/Native:

```bash
./gradlew publishToMavenLocal -PsnapshotPublish=true   # publishes artifacts, including snapshot versions, to ~/.m2
./gradlew build                                         # runs all tests including the integration test
```

No GPG signing key is required for local development — pass `-Psigning.skip=true` to skip signing,
or add `signing.skip=true` to your local `gradle.properties`.

## Development guidelines

The following guidelines should be followed during development:

1. Public interfaces only belong in `api`, `api-ext`, `sdk-api`, or `error-handling`.
2. `api` aims to remain as close to the [OTel specification](https://opentelemetry.io/docs/specs/otel/) as possible.
3. Enhancements and syntactic sugar that are not part of the OTel specification should be placed in `api-ext`.
4. 1 class per source-file is preferred
5. Invalid/default values should be implemented as constants to reduce object instantiation
6. Every API should be defined as an interface (or enum/sealed class) rather than a concrete type
7. Default implementations of function signatures in interfaces is strongly discouraged, as this blends the API/implementation
8. Default values for parameters is permissible. Default values for lambda parameters should be non-complex
9. Annotate new APIs with `@ExperimentalApi` until they are considered stable
10. Annotate new public DSL receiver interfaces (e.g. `*ConfigDsl` and `*CreationAction`) with
    `@SubclassOptInRequired(ImplementationRestricted::class)`, as callers shouldn't implement them directly.
11. Platform-specific code that isn't specific to a module (e.g. getting the current time) should go in `platform-implementations` to promote reuse
12. Don't add global state to the public API (e.g. a global `OpenTelemetry` instance or propagator), even where the OTel specification allows it. Callers should pass an instance they created themselves. See [spec notes](SPEC_NOTES.md#global-state-is-discouraged)

## Pull requests

Following this section keeps your PR moving and makes it more likely to get shipped.

### Before you start

- **Comment on the issue** You don't need to wait to be assigned, but don't pick up an
  issue that someone else has claimed or already has an open PR.
- **Agree the approach first** if the issue says it needs discussion or further scoping.
- **Keep PRs small and independent.** Each PR should be one logical change. If the work might exceed the size limit of 500 lines,
  propose a split on the issue before writing code.

### Size

- Diffs MUST be under 500 lines (additions + deletions); larger PRs will likely be closed without review. Aim for 400 to
  leave room for review changes. You can check the size with with `git diff --shortstat <base>...HEAD`.

### Opening the PR

- **Title**: a Conventional Commits summary, e.g. `fix(compat): forward shutdown to the Kotlin sampler`. PRs are
  squash-merged, so the title becomes the commit message and CHANGELOG entry.
- **Description**: fill in the PR template. Use `Fixes #123` only if the PR fully resolves the issue, otherwise
  `Part of #123`. Link the relevant spec section where it applies.
- **Checks**: run `./gradlew verify` before pushing.

### CI

- PRs must pass CI before review, unless `main` is broken. If you suspect `main` is broken please open an issue
  and optionally a PR to fix that, if there isn't one already.
- Resolve merge conflicts by merging the latest upstream `main`, not by rebasing or force-pushing, then make sure
  `./gradlew verify` and CI pass again.
- Add tests for any new code that Codecov reports as uncovered.

### Review

- Maintainers may request initial reviews from an AI reviewer.
- Fix all review comments or explain why it's not necessary, then mark comments as resolved. Once every conversation is resolved and CI is
  green, comment that the PR is ready for another review.
- If a comment needs a design decision, ask for one rather than guessing.
- Some labels trigger automation:
  - `needs author feedback`: waiting on you. This is removed when you comment, or marked 'stale' after 14 days, then closed another 14 days later.
  - `requires CLA`: closed if the CLA isn't signed within 7 days.

### CLA

Every commit author and co-author must have signed the OpenTelemetry CLA, or the `EasyCLA` check fails. The EasyCLA bot
comments with a signing link. AI tools can't sign, so don't add them as co-authors.

### AI-assisted contributions

You may use AI tools, but you are responsible for every line:

- **Review it yourself.** Understand all generated code well enough to explain it to a reviewer.
- **Run an adversarial review locally before pushing.** Ask a separate AI session to find problems in the diff: bugs,
  spec violations, errors that could escape to the host app (see [error handling](AGENTS.md#error-handling)), missing
  tests and unrelated changes. Fix the findings, or be ready to explain why they don't apply.
- AI agents should also follow [AGENTS.md](AGENTS.md).

## Adding a new target

Each Kotlin Multiplatform target adds an ongoing maintenance cost, so please [open an issue](https://github.com/open-telemetry/opentelemetry-kotlin/issues)
to discuss new targets before opening a PR. The issue should ideally explain who will use the target
and the level of ongoing maintenance you're able to give.

A new target should meet the following requirements:

1. The target should be supported on all modules or document/track what it doesn't support yet
2. Shared tests in `commonTest` should pass on the target
3. Shared tests should run in CI, or an issue should be created if the GitHub runner doesn't support the target
4. The [supported targets](README.md#supported-targets) table in the README should be updated
5. An example app should be added to [examples](examples)

New targets start at Tier 2. A target can be promoted to Tier 1 once it has had substantial
real-world testing and production usage.
