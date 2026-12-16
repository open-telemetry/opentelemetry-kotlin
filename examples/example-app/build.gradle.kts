import io.opentelemetry.kotlin.useSettingsJsToolchainRepositories
import org.jetbrains.compose.desktop.application.dsl.TargetFormat
import org.jetbrains.kotlin.gradle.plugin.KotlinPlatformType
import org.jetbrains.kotlin.gradle.plugin.mpp.NativeBuildType

plugins {
    kotlin("multiplatform")
    alias(libs.plugins.compose.multiplatform)
    alias(libs.plugins.compose.compiler)
    id("com.android.kotlin.multiplatform.library")
}

useSettingsJsToolchainRepositories()

kotlin {
    jvmToolchain(11)

    android {
        namespace = "io.opentelemetry.kotlin.example.app"
        compileSdk = 37
        minSdk = 21
    }

    jvm()

    js {
        nodejs()
        binaries.executable()
    }

    iosArm64()

    // avoid building the slow release variants
    iosSimulatorArm64().binaries.framework(listOf(NativeBuildType.DEBUG)) {
        baseName = "SharedExampleApp"
    }

    tvosArm64()

    // Compose Multiplatform doesn't support tvOS, so the tvOS app uses a SwiftUI UI instead
    tvosSimulatorArm64().binaries.framework(listOf(NativeBuildType.DEBUG)) {
        baseName = "SharedExampleApp"
    }

    applyDefaultHierarchyTemplate()

    sourceSets {
        commonMain {
            dependencies {
                implementation(project(":implementation"))
                implementation(project(":semconv"))
                implementation(libs.kotlinx.coroutines)
                implementation(project(":exporters-otlp"))
            }
        }

        val composeMain = create("composeMain") {
            dependsOn(commonMain.get())
            dependencies {
                implementation(libs.compose.runtime)
                implementation(libs.compose.foundation)
                implementation(libs.compose.material3)
                implementation(libs.compose.ui)
            }
        }

        androidMain {
            dependsOn(composeMain)
            dependencies {
                implementation(libs.androidx.activity.compose)
                implementation(project(":compat"))
            }
        }

        jvmMain {
            dependsOn(composeMain)
            dependencies {
                implementation(compose.desktop.currentOs)
                implementation(project(":compat"))
            }
        }

        getByName("iosArm64Main")
        getByName("iosSimulatorArm64Main")
        iosMain {
            dependsOn(composeMain)
        }

        tvosMain {
            dependencies {
                // tvOS has no Compose UI, but the Compose compiler plugin runs on every native
                // compilation and fails unless the runtime is on the classpath.
                implementation(libs.compose.runtime)
            }
        }

        getByName("jsMain")
    }

    compilerOptions {
        freeCompilerArgs.addAll("-Xexpect-actual-classes", "-Xsuppress-version-warnings")
        optIn.add("io.opentelemetry.kotlin.ExperimentalApi")
    }
}

composeCompiler {
    targetKotlinPlatforms.set(
        KotlinPlatformType.entries
            .filter { it != KotlinPlatformType.js }
            .asIterable()
    )
}

compose.desktop {
    application {
        mainClass = "io.opentelemetry.example.app.MainKt"

        nativeDistributions {
            targetFormats(TargetFormat.Dmg, TargetFormat.Msi, TargetFormat.Deb)
            packageName = "example-app"
            packageVersion = "1.0.0"
        }
    }
}

tasks.register<JavaExec>("runConsoleExampleApp") {
    dependsOn("jvmMainClasses")
    val compilation = kotlin.targets.named("jvm").get().compilations.named("main").get()
    classpath(
        compilation.output.allOutputs,
        compilation.runtimeDependencyFiles
    )
    mainClass.set("io.opentelemetry.example.app.console.MainKt")
}

// Convenience tasks for running platform-specific example apps
tasks.register("runJvmExampleApp") {
    dependsOn("run")
}

tasks.register("runNodeExampleApp") {
    dependsOn("jsNodeDevelopmentRun")
}

tasks.register("runAndroidExampleApp") {
    dependsOn(":examples:example-app-android:installDebug")
    doLast {
        println("Android app installed. Please launch it manually from your device/emulator.")
    }
}

tasks.register<Exec>("runIosExampleApp") {
    workingDir = file(".")
    commandLine("sh", "-c", "./run-ios.sh")
}

tasks.register<Exec>("runTvosExampleApp") {
    workingDir = file(".")
    commandLine("sh", "-c", "./run-tvos.sh")
}
