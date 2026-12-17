package io.opentelemetry.kotlin

import org.gradle.api.Project
import org.jetbrains.kotlin.gradle.dsl.KotlinMultiplatformExtension

private const val EXPERIMENTAL_API_ANNOTATION = "io.opentelemetry.kotlin.ExperimentalApi"
private const val INTERNAL_API_ANNOTATION = "io.opentelemetry.kotlin.InternalApi"
private const val IMPLEMENTATION_RESTRICTED_ANNOTATION = "io.opentelemetry.kotlin.ImplementationRestricted"
private const val SUBCLASS_OPT_IN_ANNOTATION = "kotlin.ExperimentalSubclassOptIn"

fun Project.configureOptIn(kotlin: KotlinMultiplatformExtension) {
    // @SubclassOptInRequired is still experimental in the stdlib. This only affects declarations, not consumers.
    kotlin.compilerOptions.optIn.add(SUBCLASS_OPT_IN_ANNOTATION)
    if (isOptInEnabled()) {
        kotlin.compilerOptions {
            optIn.add(EXPERIMENTAL_API_ANNOTATION)
            optIn.add(INTERNAL_API_ANNOTATION)
            optIn.add(IMPLEMENTATION_RESTRICTED_ANNOTATION)
        }
    }
}

fun Project.isOptInEnabled(): Boolean {
    return findProperty("io.opentelemetry.kotlin.enableOptIn")?.toString()?.toBoolean() ?: true
}
