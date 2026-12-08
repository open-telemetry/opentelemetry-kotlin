# Applied to the app in the minifiedTest build type only, never to release.
#
# The instrumented test runs in the app's process, and AGP leaves libraries the app already contains
# out of the test APK. Anything the test uses from them must survive R8, which means this build
# cannot catch missing consumer rules for the libraries below. Keep this list as short as possible.

# The test code and the androidx.test runner use the stdlib (e.g. kotlin.LazyKt). This also stops
# R8 shrinking the stdlib for the SDK.
-keep class kotlin.** { *; }
# The androidx.test runner calls androidx.tracing.Trace on startup.
-keep class androidx.tracing.** { *; }

# The test reads SmokeTestRun's members, which nothing else in the app reads.
-keep class io.opentelemetry.kotlin.example.app.SmokeTestRun { *; }
