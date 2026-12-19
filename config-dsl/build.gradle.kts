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
                api(project(":behavior"))
                implementation(project(":api-ext"))
                implementation(project(":sdk-common"))
                api(project(":sdk-api"))
            }
        }
        commonTest {
            dependencies {
                implementation(libs.kotlin.test)
                implementation(project(":test-fakes"))
            }
        }
        jvmTest {
            dependencies {
                implementation(libs.kotlin.test)
            }
        }
    }
}
