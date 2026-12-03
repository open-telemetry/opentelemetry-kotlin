plugins {
    kotlin("multiplatform")
    id("com.android.kotlin.multiplatform.library")
    id("io.opentelemetry.kotlin.build-logic")
    id("signing")
    id("com.vanniktech.maven.publish")
}

kotlin {
    jvmToolchain(17)
    sourceSets {
        commonMain {
            dependencies {
                api(project(":sdk-api"))
                implementation(project(":implementation"))
                implementation(project(":exporters-in-memory"))
                implementation(libs.kotlinx.coroutines)
            }
        }
        commonTest {
            dependencies {
                implementation(libs.kotlinx.coroutines.test)
            }
        }
        jvmTest {
            dependencies {
                implementation(libs.kotlin.test)
            }
        }
        getByName("jvmAndAndroidMain") {
            dependencies {
                api(project(":compat"))
                api(project(":java-typealiases"))

                api(project.dependencies.platform(libs.opentelemetry.bom))
                api(libs.opentelemetry.api)
                implementation(libs.opentelemetry.sdk)
                compileOnly(libs.bundles.junit)
            }
        }
    }
}
