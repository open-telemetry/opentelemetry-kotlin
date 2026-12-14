pluginManagement {
    includeBuild("build-logic")
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositories {
        google()
        mavenCentral()
    }
}

rootProject.name = "opentelemetry-kotlin"
include(
    ":api",
    ":error-handling",
    ":propagation-utils",
    ":propagator-b3",
    ":api-ext",
    ":context-single-slot",
    ":context-threadlocal",
    ":context-coroutines",
    ":sdk-ext",
    ":sdk-api",
    ":sdk-common",
    ":behavior",
    ":config",
    ":config-declarative",
    ":config-dsl",
    ":config-envar",
    ":config-schema",
    ":config-yaml",
    ":noop",
    ":implementation",
    ":resource-detectors",
    ":sampler-remote",
    ":model",
    ":compat",
    ":platform-implementations",
    ":platform-io",
    ":testing",
    ":test-fakes",
    ":integration-test",
    ":bom",
    ":compat-bom",
    ":semconv",
    ":benchmark-android",
    ":benchmark-jvm",
    ":benchmark-fixtures",
    ":exporters-core",
    ":exporters-in-memory",
    ":exporters-otlp",
    ":exporters-persistence",
    ":exporters-protobuf",
    ":exporters-json",
    ":span-event-bridge",
    ":java-typealiases",
    "examples:example-app",
    "examples:example-app-android",
    "examples:local-collector",
    ":smoke-test",
    ":docs-snippets",
    ":gradle-integration-test",
    ":serializable-models"
)

includeFromDir("instrumentation")

fun includeFromDir(dirName: String, maxDepth: Int = 3) {
    val dir = File(rootDir, dirName)
    val separator = Regex("[/\\\\]")
    dir.walk().maxDepth(maxDepth).forEach {
        if (it.name == "build.gradle.kts") {
            include(":$dirName:${it.parentFile.toRelativeString(dir).replace(separator, ":")}")
        }
    }
}
