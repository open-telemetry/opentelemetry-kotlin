package io.opentelemetry.kotlin

import org.gradle.api.Project
import org.jetbrains.kotlin.gradle.targets.js.nodejs.NodeJsEnvSpec
import org.jetbrains.kotlin.gradle.targets.js.nodejs.NodeJsPlugin
import org.jetbrains.kotlin.gradle.targets.js.yarn.YarnPlugin
import org.jetbrains.kotlin.gradle.targets.js.yarn.YarnRootEnvSpec

/**
 * Stops the Kotlin/JS plugin from adding Node.js and Yarn download repositories to this project.
 * settings.gradle.kts declares them instead, because it fails the build on project repositories.
 */
fun Project.useSettingsJsToolchainRepositories() {
    plugins.withType(NodeJsPlugin::class.java) {
        extensions.configure(NodeJsEnvSpec::class.java) {
            downloadBaseUrl.set(null as String?)
        }
    }
    plugins.withType(YarnPlugin::class.java) {
        extensions.configure(YarnRootEnvSpec::class.java) {
            downloadBaseUrl.set(null as String?)
        }
    }
}
