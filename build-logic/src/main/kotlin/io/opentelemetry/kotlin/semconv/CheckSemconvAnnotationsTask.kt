package io.opentelemetry.kotlin.semconv

import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.tasks.InputDirectory
import org.gradle.api.tasks.InputFiles
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction

/**
 * Fails the build if an enum value or an event property in the generated semantic conventions is
 * missing the `@IncubatingApi` or `@Deprecated` annotation that the semantic convention model
 * requires, or carries one that the model does not. Regenerate the sources with
 * `./gradlew generateSemanticConventions` to fix a failure.
 */
abstract class CheckSemconvAnnotationsTask : DefaultTask() {

    /** The `model` directory of the semantic-conventions release that the sources were generated from. */
    @get:InputDirectory
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val modelDirectory: DirectoryProperty

    @get:InputFiles
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val generatedSources: ConfigurableFileCollection

    @TaskAction
    fun check() {
        val model = SemconvAnnotations.parseModel(
            modelDirectory.get().asFileTree.matching { include("**/*.yaml") }.files.map { it.readText() }
        )
        val sources = generatedSources.files
            .filter { it.extension == "kt" }
            .associate { it.name to it.readText() }
        val mismatches = SemconvAnnotations.check(model, sources)
        if (mismatches.isNotEmpty()) {
            throw GradleException(
                mismatches.joinToString(
                    separator = "\n",
                    prefix = "Generated semantic conventions do not match the stability in the model:\n",
                    postfix = "\nRun ./gradlew generateSemanticConventions to regenerate them.",
                ) { "  $it" }
            )
        }
    }
}
