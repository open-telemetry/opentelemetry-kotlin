plugins {
    kotlin("multiplatform")
    id("com.android.kotlin.multiplatform.library")
    id("io.opentelemetry.kotlin.build-logic")
}

kotlin {
    sourceSets {
        commonMain {
            dependencies {
                implementation(project(":implementation"))
                implementation(project(":resource-detectors"))
                implementation(project(":exporters-otlp"))
                implementation(project(":semconv"))
                implementation(project(":config-declarative"))
                implementation(project(":context-threadlocal"))
                implementation(project(":context-single-slot"))
                implementation(project(":testing"))
                implementation(libs.kotlinx.coroutines)
            }
        }
        getByName("jvmAndAndroidMain") {
            dependencies {
                implementation(project(":context-coroutines"))
                implementation(project(":compat"))
            }
        }
    }
}
