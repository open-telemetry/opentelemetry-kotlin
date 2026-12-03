plugins {
    kotlin("multiplatform")
    id("com.android.kotlin.multiplatform.library")
    id("io.opentelemetry.kotlin.build-logic")
    id("signing")
    id("com.vanniktech.maven.publish")
}

kotlin {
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
                implementation(libs.junit4)
                implementation(project.dependencies.platform(libs.junit5.bom))
                implementation(libs.junit5.jupiter.api)
                implementation(libs.junit5.platform.launcher)
                runtimeOnly(libs.junit5.jupiter.engine)
            }
        }
        getByName("jvmAndAndroidMain") {
            dependencies {
                compileOnly(libs.junit4)
                compileOnly(libs.junit5.jupiter.api)
            }
        }
    }
}
