package io.opentelemetry.kotlin

import com.android.build.api.dsl.KotlinMultiplatformAndroidLibraryTarget
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.jetbrains.kotlin.gradle.dsl.KotlinJvmProjectExtension
import org.jetbrains.kotlin.gradle.dsl.KotlinMultiplatformExtension

class BuildPlugin : Plugin<Project> {

    override fun apply(project: Project) {
        project.configureDokka()
        project.useSettingsJsToolchainRepositories()
        project.pluginManager.withPlugin("org.jetbrains.kotlin.multiplatform") {
            val kotlin = project.extensions.getByType(KotlinMultiplatformExtension::class.java)
            project.configureKotlin(kotlin)
            project.configureDetekt()
            project.configureBinaryCompatValidation(kotlin)
            project.configureExplicitApiMode(kotlin)
            project.configureOptIn(kotlin)
            project.configureTest()
            project.configureAppleTests(kotlin)
            project.configureNativeTests(kotlin)

            project.pluginManager.withPlugin("com.android.kotlin.multiplatform.library") {
                val androidTarget = kotlin.extensions.getByType(KotlinMultiplatformAndroidLibraryTarget::class.java)
                project.configureKotlinAndroidTarget(androidTarget)
            }
        }
        project.pluginManager.withPlugin("org.jetbrains.kotlin.jvm") {
            val kotlin = project.extensions.getByType(KotlinJvmProjectExtension::class.java)
            project.configureDetekt()
            project.configureTest()
        }
        project.configurePublishing()
    }
}
