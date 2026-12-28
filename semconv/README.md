# semconv

This module provides Kotlin representations of OTel semantic conventions. It generates them by downloading the
OTel semantic convention schemas from Github and using [OTel weaver](https://github.com/open-telemetry/weaver)
to generate Kotlin source files. This workflow can be invoked by running `./gradlew generateSemanticConventions`.

The generated code marks what is not stable. Attributes and event classes that are not stable carry
`@IncubatingApi`, and deprecated ones carry `@Deprecated`. The values of an enum, and the properties of an event
class, only carry their own annotation when the class around them does not already have one.
`./gradlew :semconv:checkSemconvAnnotations` fails if a value or property does not match the semantic convention
model, and runs as part of `check`. If it fails, regenerate the sources.
