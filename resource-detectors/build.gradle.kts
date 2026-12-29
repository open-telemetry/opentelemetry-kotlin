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
                implementation(project(":semconv"))
            }
        }
        commonTest {
            dependencies {
                implementation(project(":config-dsl"))
                implementation(project(":test-fakes"))
            }
        }
    }
}
