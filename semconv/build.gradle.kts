import com.codingfeline.buildkonfig.compiler.FieldSpec
import de.undercouch.gradle.tasks.download.Download
import io.opentelemetry.kotlin.semconv.CheckSemconvAnnotationsTask

plugins {
    kotlin("multiplatform")
    id("com.android.kotlin.multiplatform.library")
    id("io.opentelemetry.kotlin.build-logic")
    id("signing")
    id("com.vanniktech.maven.publish")
    alias(libs.plugins.download)
    alias(libs.plugins.buildKonfig)
}

// The release version of https://github.com/open-telemetry/semantic-conventions used to generate classes
val semanticConventionsVersion = "1.46.0"
val semanticConventionsRepoZip =
    "https://github.com/open-telemetry/semantic-conventions/archive/v${semanticConventionsVersion}.zip"

// Exposes the generated semantic convention version at runtime, so that the SDK can record a schema
// URL that matches the conventions it uses. See https://opentelemetry.io/docs/specs/otel/schemas/
buildkonfig {
    packageName = "io.opentelemetry.kotlin.semconv"
    exposeObjectWithName = "SemconvBuildKonfig"

    defaultConfigs {
        buildConfigField(
            FieldSpec.Type.STRING,
            "SCHEMA_URL",
            "https://opentelemetry.io/schemas/$semanticConventionsVersion",
        )
    }
}

// Disable Detekt tasks for generated code
tasks.withType<io.gitlab.arturbosch.detekt.Detekt>().configureEach {
    enabled = false
}

tasks.register<GenerateSemanticConventionsTask>("generateSemanticConventions").configure {
    version.set(semanticConventionsVersion)
    dependsOn(refreshSemanticConventions)
}


// semconv is consumer-facing, so explicit API mode is on. The binary compatibility validator stays off
// (containsPublicApi is unset) because the API is generated and changes with every semconv version bump.
kotlin {
    explicitApi()
    sourceSets {
        commonMain {
            dependencies {
                api(project(":api"))
            }
        }
    }
}

abstract class GenerateSemanticConventionsTask @Inject constructor(
    objectFactory: ObjectFactory,
    private val execOps: ExecOperations
) : DefaultTask() {

    @Input
    val version: Property<String> = objectFactory.property<String>()

    @TaskAction
    fun run() {
        try {
            execOps.exec {
                commandLine(
                    "weaver", "registry", "generate",
                    "-r", "build/semantic-conventions-${version.get()}/model", // directory for semantic convention schemas
                    "--templates", "templates", // directory containing jinja2 templates
                    "kotlin", // use the Kotlin jinja2 template
                    "src/commonMain/kotlin/io/opentelemetry/kotlin/semconv" // output directory
                )
                isIgnoreExitValue = true
            }
        } catch (exc: Exception) {
            throw GradleException(
                "OTel weaver command failed. Is it installed and on the path?",
                exc
            )
        }
    }
}

val downloadSemanticConventions = tasks.register<Download>("downloadSemanticConventions") {
    src(semanticConventionsRepoZip)
    dest(layout.buildDirectory.file("semantic-conventions-${semanticConventionsVersion}/semantic-conventions.zip"))
    overwrite(false)
}

val refreshSemanticConventions = tasks.register<Copy>("refreshSemanticConventions") {
    dependsOn(downloadSemanticConventions)

    from(zipTree(downloadSemanticConventions.get().dest))
    eachFile(closureOf<FileCopyDetails> {
        // Remove the top level folder
        val pathParts = path.split("/")
        path = pathParts.subList(1, pathParts.size).joinToString("/")
    })
    into(layout.buildDirectory.dir("semantic-conventions-${semanticConventionsVersion}/"))
}

val checkSemconvAnnotations = tasks.register<CheckSemconvAnnotationsTask>("checkSemconvAnnotations") {
    description = "Fails if the generated enum values and event properties don't carry the stability annotations the model requires."
    group = LifecycleBasePlugin.VERIFICATION_GROUP
    dependsOn(refreshSemanticConventions)
    modelDirectory.set(layout.buildDirectory.dir("semantic-conventions-${semanticConventionsVersion}/model"))
    generatedSources.from(fileTree("src/commonMain/kotlin/io/opentelemetry/kotlin/semconv"))
}

tasks.named("check") {
    dependsOn(checkSemconvAnnotations)
}
