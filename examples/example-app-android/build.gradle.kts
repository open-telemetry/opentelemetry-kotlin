import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    id("com.android.application")
    alias(libs.plugins.compose.compiler)
}

android {
    namespace = "io.opentelemetry.kotlin.example.app.android"
    compileSdk = 37
    defaultConfig {
        applicationId = "io.opentelemetry.kotlin.example.app"
        minSdk = 24
        targetSdk = 37
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    testBuildType = "minifiedTest"
    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
        }
        create("minifiedTest") {
            initWith(getByName("release"))
            proguardFiles("proguard-minified-test-rules.pro")
            testProguardFiles("proguard-test-rules.pro")
            signingConfig = signingConfigs.getByName("debug")
        }
    }
    buildFeatures { compose = true }
    packaging {
        // pre-stripped by androidx.graphics:graphics-path - avoids an "Unable to strip" warning
        jniLibs.keepDebugSymbols += "**/libandroidx.graphics.path.so"
    }
}

kotlin {
    compilerOptions { jvmTarget.set(JvmTarget.JVM_11) }
}

dependencies {
    implementation(project(":examples:example-app"))
    implementation(libs.androidx.activity.compose)
    "minifiedTestImplementation"(project(":sdk-api"))
    androidTestImplementation(libs.androidx.test.core)
    androidTestImplementation(libs.androidx.test.junit)
    androidTestImplementation(libs.androidx.test.runner)
}
