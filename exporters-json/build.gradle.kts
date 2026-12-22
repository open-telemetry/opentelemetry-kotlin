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
                implementation(project(":api-ext"))
                implementation(project(":sdk-api"))
                implementation(project(":sdk-common"))
                implementation(project(":semconv"))
                implementation(project(":exporters-core"))
                implementation(project(":serializable-models"))
                implementation(libs.ktor.serialization.kotlinx.json)
            }
        }
        commonTest {
            dependencies {
                implementation(project(":test-fakes"))
                implementation(project(":integration-test"))
                implementation(project(":exporters-protobuf"))
                implementation(libs.kotlin.test)
                implementation(libs.kotlinx.coroutines.test)
            }
        }
        jvmTest {
            dependencies {
                implementation(libs.kotlin.test)
            }
        }
    }
}
