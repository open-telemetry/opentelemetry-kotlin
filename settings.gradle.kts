pluginManagement {
    includeBuild("build-logic")
    repositories {
        // Only Android/AndroidX artifacts are fetched from Google's repository.
        exclusiveContent {
            forRepository { google() }
            filter {
                includeGroupByRegex("androidx\\..*")
                includeGroupByRegex("com\\.android(\\..*)?")
                includeGroupByRegex("com\\.google\\.android\\..*")
                includeGroup("com.google.testing.platform")
            }
        }
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    // Kotlin/JS would add Node.js and Yarn repositories to each JS project. Build logic turns that off
    // (useSettingsJsToolchainRepositories) and they are declared below instead.
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        // Only Android/AndroidX artifacts are fetched from Google's repository.
        exclusiveContent {
            forRepository { google() }
            filter {
                includeGroupByRegex("androidx\\..*")
                includeGroupByRegex("com\\.android(\\..*)?")
                includeGroupByRegex("com\\.google\\.android\\..*")
                includeGroup("com.google.testing.platform")
            }
        }
        mavenCentral()
        ivy("https://nodejs.org/dist/") {
            name = "Node.js distributions"
            patternLayout { artifact("v[revision]/[artifact](-v[revision]-[classifier]).[ext]") }
            metadataSources { artifact() }
            content { includeModule("org.nodejs", "node") }
        }
        ivy("https://github.com/yarnpkg/yarn/releases/download/") {
            name = "Yarn distributions"
            patternLayout { artifact("v[revision]/[artifact](-v[revision]).[ext]") }
            metadataSources { artifact() }
            content { includeModule("com.yarnpkg", "yarn") }
        }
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
