import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "rw.itunda.iris.reflectionprobe"
    compileSdk = 36

    defaultConfig {
        applicationId = "rw.itunda.iris.reflectionprobe"
        minSdk = 26
        targetSdk = 36
        versionCode = 1
        versionName = "0.1"
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
        }
    }
}

kotlin {
    compilerOptions { jvmTarget.set(JvmTarget.JVM_17) }
}

dependencies {
    // Deliberately runtimeOnly: Kotlin 2.1.20 must never inspect LiteRT-LM's Kotlin metadata.
    runtimeOnly("com.google.ai.edge.litertlm:litertlm-android:0.21.0")
}
